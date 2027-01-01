#include "prism/gpu/diagnostics.hpp"

#include "prism/gpu/device.hpp"
#include "prism/gpu/physical_device.hpp"
#include "prism/util/logging.hpp"

#include <algorithm>
#include <atomic>
#include <iterator>
#include <fstream>
#include <iostream>
#include <sstream>
#include <cstdlib>
#include <mutex>
#include <set>
#include <string>
#include <vector>

#include <chrono>
#include <thread>
#include <utility>

#ifdef _WIN32
#include <process.h>
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#else
#include <unistd.h>
#endif

namespace gpu::diagnostics {
namespace {

std::atomic<bool> g_enabled{false};
std::atomic<bool> g_reported{false};

std::mutex g_markerMutex;
std::filesystem::path g_marker;

void writeLostDeviceMarker() {
    std::lock_guard<std::mutex> lock(g_markerMutex);
    if (g_marker.empty()) return;
#ifdef _WIN32
    const long long pid = _getpid();
#else
    const long long pid = getpid();
#endif
    std::ofstream out(g_marker, std::ios::binary | std::ios::trunc);
    out << pid << '\n';
}

// Checkpoint markers are pointers that must outlive the command buffers: names are kept for the process.
const char *intern(std::string_view name) {
    static std::mutex mutex;
    static std::set<std::string, std::less<>> names;
    std::lock_guard<std::mutex> lock(mutex);
    auto it = names.find(name);
    if (it == names.end()) it = names.emplace(name).first;
    return it->c_str();
}

const char *stageName(VkPipelineStageFlagBits stage) {
    switch (stage) {
        case VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT: return "top";
        case VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT: return "bottom";
        default: return "other";
    }
}

} // namespace

// ---- Nsight Aftermath (development only). The SDK's few declarations needed here are written out rather than
// included: its headers and library are not part of this repository, and the DLL is loaded only when asked for.
namespace aftermath {

#ifdef _WIN32
#define AFTERMATH_CALL __cdecl
#else
#define AFTERMATH_CALL
#endif

using CrashDumpCb = void(AFTERMATH_CALL *)(const void *dump, uint32_t size, void *user);
using ShaderDebugInfoCb = void(AFTERMATH_CALL *)(const void *info, uint32_t size, void *user);
using EnableFn = int(AFTERMATH_CALL *)(uint32_t version, uint32_t watchedApis, uint32_t flags, CrashDumpCb crashDump,
                                ShaderDebugInfoCb shaderDebugInfo, void *description, void *resolveMarker, void *user);
using StatusFn = int(AFTERMATH_CALL *)(int *status);

constexpr uint32_t kVersionApi = 0x000021B;  // GFSDK_Aftermath_Version_API of SDK 2026.3
constexpr uint32_t kWatchVulkan = 0x2;       // GFSDK_Aftermath_GpuCrashDumpWatchedApiFlags_Vulkan
constexpr int kResultSuccess = 0x1;
constexpr int kStatusCollectingDataFailed = 2;
constexpr int kStatusFinished = 4;
constexpr int kStatusUnknown = 5;

std::atomic<bool> g_on{false};
StatusFn g_status = nullptr;
std::atomic<int> g_files{0};

std::filesystem::path folder() {
    const char *dir = std::getenv("RADIANTE_AFTERMATH_DIR");
    std::filesystem::path path = dir != nullptr ? std::filesystem::path(dir) : std::filesystem::current_path() / "aftermath";
    std::error_code ignored;
    std::filesystem::create_directories(path, ignored);
    return path;
}

void write(const std::string &name, const void *data, uint32_t size) {
    const std::filesystem::path path = folder() / name;
    std::ofstream out(path, std::ios::binary | std::ios::trunc);
    out.write(static_cast<const char *>(data), size);
    std::cerr << "[gpu] aftermath wrote " << path.string() << " (" << size << " bytes)" << std::endl;
}

void AFTERMATH_CALL onCrashDump(const void *dump, uint32_t size, void *) {
    write("radiante-" + std::to_string(std::chrono::system_clock::now().time_since_epoch().count()) + ".nv-gpudmp",
          dump, size);
}

void AFTERMATH_CALL onShaderDebugInfo(const void *info, uint32_t size, void *) {
    write("shader-" + std::to_string(g_files.fetch_add(1)) + ".nvdbg", info, size);
}

// Waits for the crash dump to be written before the process may go on to exit.
void awaitDump() {
    if (!g_on || g_status == nullptr) return;
    const auto start = std::chrono::steady_clock::now();
    int status = kStatusUnknown;
    while (std::chrono::steady_clock::now() - start < std::chrono::seconds(15)) {
        if (g_status(&status) != kResultSuccess) break;
        if (status == kStatusFinished || status == kStatusCollectingDataFailed || status == kStatusUnknown) break;
        std::this_thread::sleep_for(std::chrono::milliseconds(50));
    }
    std::cerr << "[gpu] aftermath crash dump status " << status << std::endl;
}

} // namespace aftermath

bool checkpointsRequested() {
    static const bool requested = std::getenv("RADIANTE_GPU_CHECKPOINTS") != nullptr;
    return requested;
}

void setCheckpointsEnabled(bool enabled) {
    g_enabled = enabled;
}

void checkpoint(VkCommandBuffer commandBuffer, std::string_view name) {
    if (!g_enabled || vkCmdSetCheckpointNV == nullptr) return;
    vkCmdSetCheckpointNV(commandBuffer, intern(name));
}

void reportLostDevice(VkQueue queue, const char *queueName) {
    if (!g_enabled || queue == VK_NULL_HANDLE || vkGetQueueCheckpointDataNV == nullptr) return;
    uint32_t count = 0;
    vkGetQueueCheckpointDataNV(queue, &count, nullptr);
    std::vector<VkCheckpointDataNV> data(count, {VK_STRUCTURE_TYPE_CHECKPOINT_DATA_NV});
    vkGetQueueCheckpointDataNV(queue, &count, data.data());
    // Straight to stderr as well: the log the mod drains is read by a render thread that may be the one stuck.
    std::ostringstream text;
    text << "[gpu] device lost; " << queueName << " queue checkpoints (" << count << "):\n";
    for (const auto &point : data) {
        text << "[gpu]   " << stageName(point.stage) << " "
             << (point.pCheckpointMarker != nullptr ? static_cast<const char *>(point.pCheckpointMarker) : "?") << "\n";
    }
    std::cerr << text.str() << std::flush;
    radiante::err() << text.str() << std::flush;
}

void setLostDeviceMarker(const std::filesystem::path &file) {
    std::lock_guard<std::mutex> lock(g_markerMutex);
    g_marker = file;
}

void onResult(VkResult result, VkQueue mainQueue, VkQueue secondaryQueue) {
    if (result != VK_ERROR_DEVICE_LOST || g_reported.exchange(true)) return;
    writeLostDeviceMarker();
    reportLostDevice(mainQueue, "main");
    if (secondaryQueue != mainQueue) reportLostDevice(secondaryQueue, "secondary");
    aftermath::awaitDump();
}

bool enableAftermath() {
#ifdef _WIN32
    const char *library = std::getenv("RADIANTE_AFTERMATH");
    if (library == nullptr || aftermath::g_on) return aftermath::g_on;
    HMODULE module = LoadLibraryA(library);
    if (module == nullptr) {
        radiante::err() << "[gpu] aftermath: could not load " << library << std::endl;
        return false;
    }
    auto enable = reinterpret_cast<aftermath::EnableFn>(GetProcAddress(module, "GFSDK_Aftermath_EnableGpuCrashDumps"));
    aftermath::g_status =
        reinterpret_cast<aftermath::StatusFn>(GetProcAddress(module, "GFSDK_Aftermath_GetCrashDumpStatus"));
    if (enable == nullptr || aftermath::g_status == nullptr) return false;
    const int result = enable(aftermath::kVersionApi, aftermath::kWatchVulkan, 0, aftermath::onCrashDump,
                              aftermath::onShaderDebugInfo, nullptr, nullptr, nullptr);
    aftermath::g_on = result == aftermath::kResultSuccess;
    radiante::err() << "[gpu] aftermath crash dumps " << (aftermath::g_on ? "on" : "failed") << " (" << std::hex
                    << result << std::dec << ")" << std::endl;
    return aftermath::g_on;
#else
    return false;
#endif
}

namespace {

bool notes() {
    return Device::mobile();
}

// "123 MB free, 456 MB used by the game, 7890 memory regions", as Linux and Android tell it; nothing elsewhere.
std::string memoryNow() {
#ifdef __linux__
    const auto field = [](const char *file, std::string_view name) {
        std::ifstream stream(file);
        std::string line;
        while (std::getline(stream, line)) {
            if (line.starts_with(name)) return std::strtol(line.c_str() + name.size(), nullptr, 10) / 1024;
        }
        return -1L;
    };
    std::ostringstream text;
    text << ", " << field("/proc/meminfo", "MemAvailable:") << " MB free, " << field("/proc/self/status", "VmRSS:")
         << " MB used by the game, ";
    // Android ends a process at 65530 memory regions, however much memory is left, and the compiler of an Adreno driver
    // takes two for each of its tens of thousands of blocks. Counting them takes 10 ms, as long as twenty pipelines that
    // come from the driver's cache, so it is done once a second at the most.
    static std::mutex mutex;
    static std::chrono::steady_clock::time_point counted;
    static std::ptrdiff_t regions = 0;
    const std::scoped_lock lock(mutex);
    const auto now = std::chrono::steady_clock::now();
    if (regions == 0 || now - counted >= std::chrono::seconds(1)) {
        std::ifstream maps("/proc/self/maps");
        regions = std::count(std::istreambuf_iterator<char>(maps), std::istreambuf_iterator<char>(), '\n');
        counted = now;
    }
    text << regions << " memory regions";
    return text.str();
#else
    return "";
#endif
}

constexpr int kNotedFrames = 2;
std::atomic<int> g_notedFrames{0};

} // namespace

namespace {
std::filesystem::path g_compilingMark;
std::mutex g_compilingMutex;
int g_compiling = 0;
} // namespace

void setCompilingMark(std::filesystem::path file) {
    g_compilingMark = std::move(file);
}

BuildNote::BuildNote(std::string what) : what_(std::move(what)), start_(std::chrono::steady_clock::now()) {
    if (!notes()) return;
    radiante::err() << "[Build] compiling " << what_ << memoryNow() << std::endl;
    if (g_compilingMark.empty()) return;
    const std::scoped_lock lock(g_compilingMutex);
    g_compiling++;
    std::ofstream(g_compilingMark, std::ios::trunc) << what_ << std::endl;
    if (const char *crash = std::getenv("RADIANTE_COMPILE_CRASH"); crash != nullptr && what_.find(crash) != std::string::npos) {
        std::_Exit(3);
    }
}

BuildNote::~BuildNote() {
    if (!notes()) return;
    if (!g_compilingMark.empty()) {
        const std::scoped_lock lock(g_compilingMutex);
        std::error_code ignored;
        if (--g_compiling == 0) std::filesystem::remove(g_compilingMark, ignored);
    }
    const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - start_).count();
    radiante::err() << "[Build] compiled " << what_ << " in " << ms << " ms" << memoryNow() << std::endl;
}

namespace {
std::atomic<bool> g_pipelineStats{false};
} // namespace

bool pipelineStatsRequested() {
    static const bool requested = std::getenv("RADIANTE_PIPELINE_STATS") != nullptr;
    return requested;
}

void setPipelineStatsEnabled(bool enabled) {
    g_pipelineStats = enabled;
}

bool pipelineStatsEnabled() {
    return g_pipelineStats;
}

void logPipelineStats(VkDevice device, VkPipeline pipeline, std::string_view what) {
    const VkPipelineInfoKHR info{VK_STRUCTURE_TYPE_PIPELINE_INFO_KHR, nullptr, pipeline};
    uint32_t count = 0;
    if (vkGetPipelineExecutablePropertiesKHR(device, &info, &count, nullptr) != VK_SUCCESS) return;
    std::vector<VkPipelineExecutablePropertiesKHR> executables(
        count, {VK_STRUCTURE_TYPE_PIPELINE_EXECUTABLE_PROPERTIES_KHR});
    if (vkGetPipelineExecutablePropertiesKHR(device, &info, &count, executables.data()) != VK_SUCCESS) return;
    for (uint32_t index = 0; index < count; index++) {
        const VkPipelineExecutableInfoKHR which{VK_STRUCTURE_TYPE_PIPELINE_EXECUTABLE_INFO_KHR, nullptr, pipeline, index};
        uint32_t size = 0;
        if (vkGetPipelineExecutableStatisticsKHR(device, &which, &size, nullptr) != VK_SUCCESS) continue;
        std::vector<VkPipelineExecutableStatisticKHR> statistics(size,
                                                                 {VK_STRUCTURE_TYPE_PIPELINE_EXECUTABLE_STATISTIC_KHR});
        if (vkGetPipelineExecutableStatisticsKHR(device, &which, &size, statistics.data()) != VK_SUCCESS) continue;
        std::ostringstream line;
        line << "[Stats] " << what << " | " << executables[index].name << " | subgroup " << executables[index].subgroupSize;
        for (const VkPipelineExecutableStatisticKHR &statistic : statistics) {
            line << " | " << statistic.name << " ";
            switch (statistic.format) {
                case VK_PIPELINE_EXECUTABLE_STATISTIC_FORMAT_BOOL32_KHR: line << statistic.value.b32; break;
                case VK_PIPELINE_EXECUTABLE_STATISTIC_FORMAT_INT64_KHR: line << statistic.value.i64; break;
                case VK_PIPELINE_EXECUTABLE_STATISTIC_FORMAT_UINT64_KHR: line << statistic.value.u64; break;
                default: line << statistic.value.f64; break;
            }
        }
        radiante::err() << line.str() << std::endl;
    }
}

void noteImage(VkPhysicalDevice physicalDevice, VkFormat format, VkImageUsageFlags usage) {
    if (!notes()) return;
    static std::mutex mutex;
    static std::set<std::pair<VkFormat, VkImageUsageFlags>> seen;
    std::scoped_lock lock(mutex);
    if (!seen.emplace(format, usage).second) return;
    VkFormatProperties properties{};
    vkGetPhysicalDeviceFormatProperties(physicalDevice, format, &properties);
    const std::pair<VkImageUsageFlagBits, VkFormatFeatureFlagBits> needs[] = {
        {VK_IMAGE_USAGE_SAMPLED_BIT, VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT},
        {VK_IMAGE_USAGE_STORAGE_BIT, VK_FORMAT_FEATURE_STORAGE_IMAGE_BIT},
        {VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT, VK_FORMAT_FEATURE_COLOR_ATTACHMENT_BIT},
        {VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT, VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT},
    };
    VkFormatFeatureFlags missing = 0;
    for (const auto &[use, feature] : needs) {
        if ((usage & use) != 0 && (properties.optimalTilingFeatures & feature) == 0) missing |= feature;
    }
    radiante::err() << "[Image] format " << format << " usage " << usage
                    << (missing == 0 ? " ok" : " NOT SUPPORTED, lacks features " + std::to_string(missing)) << std::endl;
}

void restartFirstFrames() {
    g_notedFrames = 0;
}

void noteFirstFrames(std::string_view pass) {
    if (g_notedFrames.load(std::memory_order_relaxed) >= kNotedFrames || !notes()) return;
    radiante::err() << "[Frame] recorded " << pass << std::endl;
    if (pass == "end") {
        g_notedFrames++;
        radiante::err() << "[Frame] whole frame recorded" << memoryNow() << std::endl;
    }
}

} // namespace gpu::diagnostics
