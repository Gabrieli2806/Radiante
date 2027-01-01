#include "prism/render/traced_size.hpp"

#include "prism/render/gpu_profiler.hpp"
#include "prism/render/traced_size_control.hpp"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>

namespace traced_size {
namespace {

using Clock = std::chrono::steady_clock;

// Written by the settings, read while a frame is recorded.
std::atomic<uint32_t> g_framesPerSecond = 0;
std::atomic<uint32_t> g_leastPercent = 100;
std::atomic<uint32_t> g_fixedPercent = 0;
std::atomic<uint32_t> g_percent = 100;

VkExtent2D g_least{};
VkExtent2D g_now{};
TracedSizeControl g_control;
Clock::time_point g_lastFrame;

// The smallest share both the upscaler and the player allow; 1 where the size is not to move.
double leastShare(VkExtent2D whole) {
    if (g_least.width == 0 || g_least.height == 0 || whole.width == 0 || whole.height == 0) return 1.0;
    const double upscaler = std::max(static_cast<double>(g_least.width) / whole.width,
                                     static_cast<double>(g_least.height) / whole.height);
    return std::clamp(std::max(upscaler, g_leastPercent / 100.0), 0.0, 1.0);
}

double shareOf(VkExtent2D whole) {
    const Clock::time_point now = Clock::now();
    const double sinceLast = std::chrono::duration<double, std::milli>(now - g_lastFrame).count();
    g_lastFrame = now;

    const double least = leastShare(whole);
    if (least > 1.0 - TracedSizeControl::STEP * 0.5) {
        g_control = {};
        return 1.0;
    }
    if (g_fixedPercent > 0) return std::clamp(g_fixedPercent / 100.0, least, 1.0);
    const uint32_t wanted = g_framesPerSecond;
    const GpuProfiler::LastFrame last = GpuProfiler::lastFrame();
    return g_control.next(last.ms, last.share, sinceLast, wanted > 0 ? 1000.0 / wanted : 0.0, least);
}

} // namespace

void reset() {
    g_least = {};
    g_now = {};
    g_control = {};
}

void allow(VkExtent2D least) {
    g_least = least;
}

void setWanted(uint32_t framesPerSecond, uint32_t leastPercent, uint32_t fixedPercent) {
    g_framesPerSecond = framesPerSecond;
    g_leastPercent = leastPercent;
    g_fixedPercent = fixedPercent;
}

VkExtent2D begin(VkExtent2D whole) {
    const double share = shareOf(whole);
    const auto part = [share](uint32_t all, uint32_t least) {
        return std::clamp(static_cast<uint32_t>(std::lround(all * share)), std::min(std::max(least, 1u), all), all);
    };
    g_now = {part(whole.width, g_least.width), part(whole.height, g_least.height)};
    g_percent = static_cast<uint32_t>(std::lround(share * 100.0));
    GpuProfiler::noteShare(share);
    return g_now;
}

VkExtent2D now() {
    return g_now;
}

uint32_t percent() {
    return g_percent;
}

} // namespace traced_size
