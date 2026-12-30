#include "prism/render/framegen/reflex.hpp"

#include "prism/util/logging.hpp"

#include <algorithm>
#include <array>
#include <chrono>
#include <cstring>
#include <mutex>
#include <ostream>
#include <vector>

namespace framegen {
namespace {

// A lost signal (the swapchain rebuilt in the middle of a frame) must never stall the game for longer.
constexpr uint64_t kSleepTimeoutNs = 100'000'000ull;
// Frames whose simulation start is kept until their present, and presents averaged into the latency.
constexpr size_t kTrackedFrames = 16;
constexpr size_t kLatencySamples = 64;

using Clock = std::chrono::steady_clock;

// Everything Reflex keeps, behind one lock: the render thread and Java's swapchain hooks both call in.
struct State {
    std::mutex mutex;
    VkDevice device = VK_NULL_HANDLE;
    bool supported = false; // the extensions and present ids are enabled on the device
    int mode = 0;           // the player's choice: 0 off, 1 low latency, 2 low latency with Boost
    VkSwapchainKHR swapchain = VK_NULL_HANDLE;
    // The mode last given to the swapchain; -1 until this swapchain has one.
    int appliedMode = -1;
    // Signalled by the driver when the CPU should start the next frame.
    VkSemaphore sleepSemaphore = VK_NULL_HANDLE;
    uint64_t sleepValue = 0;
    // The present id of the frame being made: its markers and its present carry it, which ties them together.
    uint64_t frameId = 0;
    // Chained into Minecraft's structures, so they live on until the create or present call reads them, right after
    // on the same thread.
    VkSwapchainLatencyCreateInfoNV swapchainLatency{VK_STRUCTURE_TYPE_SWAPCHAIN_LATENCY_CREATE_INFO_NV};
    VkPresentIdKHR presentId{VK_STRUCTURE_TYPE_PRESENT_ID_KHR};
    uint64_t presentIdValue = 0;
    // Each frame's simulation start, by id modulo kTrackedFrames, for the latency to its present.
    std::array<uint64_t, kTrackedFrames> startedId{};
    std::array<Clock::time_point, kTrackedFrames> startedAt{};
    // The frame whose present frame generation took, made on its present thread.
    uint64_t presentTaken = 0;
    // The last latencies to a present, in seconds.
    std::array<double, kLatencySamples> latency{};
    size_t latencyCount = 0;
    size_t latencyNext = 0;

    bool usable() const {
        return supported && device != VK_NULL_HANDLE && vkSetLatencySleepModeNV != nullptr &&
               vkLatencySleepNV != nullptr && vkSetLatencyMarkerNV != nullptr;
    }

    // Has a swapchain whose frames it marks, Reflex on or off.
    bool marking() const {
        return usable() && swapchain != VK_NULL_HANDLE;
    }

    bool ensureSleepSemaphore() {
        if (sleepSemaphore != VK_NULL_HANDLE) return true;
        VkSemaphoreTypeCreateInfo type{VK_STRUCTURE_TYPE_SEMAPHORE_TYPE_CREATE_INFO};
        type.semaphoreType = VK_SEMAPHORE_TYPE_TIMELINE;
        type.initialValue = 0;
        const VkSemaphoreCreateInfo info{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO, &type};
        if (vkCreateSemaphore(device, &info, nullptr, &sleepSemaphore) != VK_SUCCESS) {
            sleepSemaphore = VK_NULL_HANDLE;
            return false;
        }
        sleepValue = 0;
        return true;
    }
};

State g_state;

std::ostream &reflexOut() {
    return radiante::out() << "[Reflex] ";
}

// Puts `structure` at the front of the pNext chain that starts at `head`. A chain that holds it already (the same
// structure handed over twice) keeps it where it is: linking it a second time would close a loop.
template <typename Structure>
void chainFront(const void *&head, Structure &structure) {
    const auto *self = reinterpret_cast<const VkBaseInStructure *>(&structure);
    for (auto *link = static_cast<const VkBaseInStructure *>(head); link != nullptr; link = link->pNext) {
        if (link == self) return;
    }
    structure.pNext = head;
    head = &structure;
}

} // namespace

bool Reflex::deviceSupports(VkPhysicalDevice physicalDevice) {
    uint32_t count = 0;
    vkEnumerateDeviceExtensionProperties(physicalDevice, nullptr, &count, nullptr);
    std::vector<VkExtensionProperties> extensions(count);
    vkEnumerateDeviceExtensionProperties(physicalDevice, nullptr, &count, extensions.data());
    const auto has = [&extensions](const char *name) {
        return std::any_of(extensions.begin(), extensions.end(), [name](const VkExtensionProperties &extension) {
            return std::strcmp(extension.extensionName, name) == 0;
        });
    };
    return has(VK_NV_LOW_LATENCY_2_EXTENSION_NAME) && has(VK_KHR_PRESENT_ID_EXTENSION_NAME);
}

void Reflex::setDevice(VkDevice device, bool enabled) {
    std::scoped_lock lock(g_state.mutex);
    g_state.device = device;
    g_state.supported = enabled;
    g_state.swapchain = VK_NULL_HANDLE;
    g_state.appliedMode = -1;
    // A semaphore of an earlier device went with it.
    g_state.sleepSemaphore = VK_NULL_HANDLE;
    g_state.sleepValue = 0;
    reflexOut() << (enabled ? "available (VK_NV_low_latency2)" : "not supported here") << std::endl;
}

bool Reflex::isSupported() {
    std::scoped_lock lock(g_state.mutex);
    return g_state.usable();
}

void Reflex::setMode(int mode) {
    std::scoped_lock lock(g_state.mutex);
    g_state.mode = std::clamp(mode, 0, 2);
}

void Reflex::chainSwapchainCreate(void *createInfo) {
    std::scoped_lock lock(g_state.mutex);
    if (!g_state.usable() || createInfo == nullptr) return;
    // Always on where supported: switching Reflex is then only a sleep mode, never a new swapchain.
    g_state.swapchainLatency.latencyModeEnable = VK_TRUE;
    chainFront(static_cast<VkSwapchainCreateInfoKHR *>(createInfo)->pNext, g_state.swapchainLatency);
}

void Reflex::setSwapchain(VkSwapchainKHR swapchain) {
    std::scoped_lock lock(g_state.mutex);
    g_state.swapchain = swapchain;
    g_state.appliedMode = -1;
}

void Reflex::chainPresent(void *presentInfo) {
    std::scoped_lock lock(g_state.mutex);
    if (!g_state.marking() || presentInfo == nullptr || g_state.frameId == 0) return;
    auto *info = static_cast<VkPresentInfoKHR *>(presentInfo);
    if (info->swapchainCount != 1) return;
    // Two presents in one of Reflex's frames (a loading screen draws on its own): each id has to be greater than the last.
    if (g_state.frameId <= g_state.presentIdValue) return;
    g_state.presentIdValue = g_state.frameId;
    g_state.presentId.swapchainCount = 1;
    g_state.presentId.pPresentIds = &g_state.presentIdValue;
    chainFront(info->pNext, g_state.presentId);
}

void Reflex::beginFrame() {
    std::scoped_lock lock(g_state.mutex);
    if (!g_state.usable() || g_state.swapchain == VK_NULL_HANDLE) return;

    const int mode = g_state.mode;
    if (mode != g_state.appliedMode) {
        VkLatencySleepModeInfoNV sleepMode{VK_STRUCTURE_TYPE_LATENCY_SLEEP_MODE_INFO_NV};
        sleepMode.lowLatencyMode = mode != 0 ? VK_TRUE : VK_FALSE;
        sleepMode.lowLatencyBoost = mode == 2 ? VK_TRUE : VK_FALSE;
        sleepMode.minimumIntervalUs = 0;
        if (vkSetLatencySleepModeNV(g_state.device, g_state.swapchain, &sleepMode) == VK_SUCCESS) {
            g_state.appliedMode = mode;
            reflexOut() << (mode == 2 ? "low latency + boost" : mode == 1 ? "low latency" : "off") << std::endl;
        }
    }
    // Every frame gets an id, Reflex on or off: its markers and its present carry it.
    g_state.frameId++;
    if (mode == 0 || !g_state.ensureSleepSemaphore()) return;

    // The sleep is what lowers latency: the driver signals the semaphore when the CPU should start the frame, so input
    // is read as late as the GPU allows instead of frames queueing up ahead of it.
    VkLatencySleepInfoNV sleep{VK_STRUCTURE_TYPE_LATENCY_SLEEP_INFO_NV};
    sleep.signalSemaphore = g_state.sleepSemaphore;
    sleep.value = ++g_state.sleepValue;
    if (vkLatencySleepNV(g_state.device, g_state.swapchain, &sleep) != VK_SUCCESS) return;
    VkSemaphoreWaitInfo wait{VK_STRUCTURE_TYPE_SEMAPHORE_WAIT_INFO};
    wait.semaphoreCount = 1;
    wait.pSemaphores = &g_state.sleepSemaphore;
    wait.pValues = &g_state.sleepValue;
    vkWaitSemaphores(g_state.device, &wait, kSleepTimeoutNs);
}

void Reflex::marker(int marker) {
    std::scoped_lock lock(g_state.mutex);
    if (!g_state.marking() || g_state.frameId == 0) return;
    if (marker < VK_LATENCY_MARKER_SIMULATION_START_NV || marker > VK_LATENCY_MARKER_TRIGGER_FLASH_NV) return;
    VkSetLatencyMarkerInfoNV info{VK_STRUCTURE_TYPE_SET_LATENCY_MARKER_INFO_NV};
    info.presentID = g_state.frameId;
    info.marker = static_cast<VkLatencyMarkerNV>(marker);
    vkSetLatencyMarkerNV(g_state.device, g_state.swapchain, &info);

    const size_t slot = g_state.frameId % kTrackedFrames;
    if (marker == VK_LATENCY_MARKER_SIMULATION_START_NV) {
        g_state.startedId[slot] = g_state.frameId;
        g_state.startedAt[slot] = Clock::now();
    } else if (marker == VK_LATENCY_MARKER_PRESENT_END_NV && g_state.presentTaken != g_state.frameId &&
               g_state.startedId[slot] == g_state.frameId) {
        // Minecraft's present showed this frame itself.
        g_state.latency[g_state.latencyNext] =
            std::chrono::duration<double>(Clock::now() - g_state.startedAt[slot]).count();
        g_state.latencyNext = (g_state.latencyNext + 1) % kLatencySamples;
        g_state.latencyCount = std::min(g_state.latencyCount + 1, kLatencySamples);
    }
}

uint64_t Reflex::takePresent() {
    std::scoped_lock lock(g_state.mutex);
    g_state.presentTaken = g_state.frameId;
    return g_state.frameId;
}

void Reflex::presentedOnThread(uint64_t frameId) {
    std::scoped_lock lock(g_state.mutex);
    const size_t slot = frameId % kTrackedFrames;
    if (frameId == 0 || g_state.startedId[slot] != frameId) return;
    g_state.latency[g_state.latencyNext] =
        std::chrono::duration<double>(Clock::now() - g_state.startedAt[slot]).count();
    g_state.latencyNext = (g_state.latencyNext + 1) % kLatencySamples;
    g_state.latencyCount = std::min(g_state.latencyCount + 1, kLatencySamples);
}

float Reflex::latencyMs(int part) {
    std::scoped_lock lock(g_state.mutex);
    if (part == 4) {
        if (g_state.latencyCount == 0) return -1.0f;
        double total = 0.0;
        for (size_t i = 0; i < g_state.latencyCount; i++) total += g_state.latency[i];
        return static_cast<float>(total / static_cast<double>(g_state.latencyCount) * 1000.0);
    }
    if (!g_state.marking() || vkGetLatencyTimingsNV == nullptr) return -1.0f;
    VkGetLatencyMarkerInfoNV info{VK_STRUCTURE_TYPE_GET_LATENCY_MARKER_INFO_NV};
    vkGetLatencyTimingsNV(g_state.device, g_state.swapchain, &info);
    if (info.timingCount == 0) return -1.0f;
    std::vector<VkLatencyTimingsFrameReportNV> reports(info.timingCount,
                                                       {VK_STRUCTURE_TYPE_LATENCY_TIMINGS_FRAME_REPORT_NV});
    info.pTimings = reports.data();
    vkGetLatencyTimingsNV(g_state.device, g_state.swapchain, &info);
    uint64_t total = 0;
    uint32_t frames = 0;
    for (uint32_t i = 0; i < info.timingCount; i++) {
        const VkLatencyTimingsFrameReportNV &frame = reports[i];
        uint64_t start = 0;
        uint64_t end = 0;
        switch (part) {
            case 0: start = frame.simStartTimeUs; end = frame.gpuRenderEndTimeUs; break;
            case 1: start = frame.simStartTimeUs; end = frame.simEndTimeUs; break;
            case 2: start = frame.renderSubmitStartTimeUs; end = frame.renderSubmitEndTimeUs; break;
            case 3: start = frame.gpuRenderStartTimeUs; end = frame.gpuRenderEndTimeUs; break;
            default: return -1.0f;
        }
        // A frame the driver has not finished timing (or one a marker was missing from) reports zeros.
        if (start == 0 || end <= start) continue;
        total += end - start;
        frames++;
    }
    return frames == 0 ? -1.0f : static_cast<float>(static_cast<double>(total) / frames / 1000.0);
}

} // namespace framegen
