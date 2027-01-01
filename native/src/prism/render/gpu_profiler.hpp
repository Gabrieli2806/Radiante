#pragma once

#include "prism/gpu/gpu.hpp"

#include <string>
#include <string_view>

// GPU time per stage of the world pipeline, from timestamp queries, averaged over 60 frames: shown on the F3 screen
// (summary()) and, with the environment variable RADIANTE_GPU_PROFILE set, logged to stdout every 300 frames
// ("[gpu profile]"). Off only when the query pool could not be made; mark() also leaves a GPU checkpoint when those
// are on (gpu::diagnostics).
namespace GpuProfiler {

bool enabled();

// RADIANTE_GPU_PROFILE is set: the per-stage averages are also logged.
bool verbose();

// The last averages, "3.98 ms (prepare 0.26, flux_lamps 0.51, DLSS 1.74)", or empty before the first.
std::string summary();
// A step within a module, timed only when the marks are exact (RADIANTE_GPU_EXACT).
void detail(VkCommandBuffer commandBuffer, std::string_view name);

// The end of one of the ray tracing module's passes: a mark too, but on a phone, whose frame has some thirty, only when
// asked (RADIANTE_GPU_PROFILE, RADIANTE_GPU_EXACT). There the module as a whole is timed.
void pass(VkCommandBuffer commandBuffer, std::string_view name);
bool everyPass();
// Frames averaged into a summary, 60 unless set; and what was measured so far forgotten, where something else starts.
void setReportFrames(uint32_t frames);
void restart();

// What the last frame that came out of the GPU took, and the share it was noted with (noteShare, for the frame being
// recorded); ms is 0 where beginFrame found none new.
struct LastFrame {
    double ms = 0.0;
    double share = 1.0;
};
void noteShare(double share);
LastFrame lastFrame();

// Short-window GPU timing probe for "Optimize for my GPU": clears recorded probe samples, reports how many completed
// frames were timed since resetProbe(), and computes their outlier-trimmed mean in milliseconds.
void resetProbe();
uint32_t probeFrameCount();
double probeTrimmedMeanMs();

// At the start of a frame's world commands: collects what this frame slot measured the last time it was used (that
// frame has completed) and starts measuring anew.
void beginFrame(VkDevice device, VkPhysicalDevice physicalDevice, VkCommandBuffer commandBuffer, uint32_t frameIndex);

// The GPU time since the previous mark, or since the frame began, is counted under name.
void mark(VkCommandBuffer commandBuffer, std::string_view name);

// Destroys the query pool; nothing may be running on the GPU. Measuring starts afresh if a frame begins again.
void release();

} // namespace GpuProfiler
