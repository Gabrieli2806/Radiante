#pragma once

#include "prism/all_extern.hpp"

#include <chrono>
#include <filesystem>
#include <string>
#include <string_view>

// GPU hang diagnostics. With RADIANTE_GPU_CHECKPOINTS set (and an NVIDIA driver), every GPU profiler mark also
// leaves a checkpoint in the command stream; when the device is lost, the last checkpoint each queue passed and
// the ones it had not yet reached are printed, which names the pass that hung.
namespace gpu::diagnostics {

bool checkpointsRequested();
void setCheckpointsEnabled(bool enabled);

void checkpoint(VkCommandBuffer commandBuffer, std::string_view name);
// Prints the checkpoints of a lost device's queue.
void reportLostDevice(VkQueue queue, const char *queueName);
// Checks a result for a lost device; reports the given queues once, and writes the lost-device marker.
void onResult(VkResult result, VkQueue mainQueue, VkQueue secondaryQueue);
// The file a lost device writes this process's id to, for the mod's count of sessions that lost the GPU
// (GpuCrashGuard.NATIVE_MARKER), checkpoints or not: the JVM may not live to count the loss itself.
void setLostDeviceMarker(const std::filesystem::path &file);

// Nsight Aftermath GPU crash dumps, for development only. RADIANTE_AFTERMATH names the SDK's
// GFSDK_Aftermath_Lib.x64.dll (it is not shipped or linked); when it loads, a lost device leaves a crash dump
// (page fault or hang, the faulting address, the shaders that were running) and the driver's shader debug
// information in RADIANTE_AFTERMATH_DIR, or aftermath/ under the game folder. Called before the device is created.
bool enableAftermath();

// On a device that traces with ray queries only (a phone), a line before the driver compiles something and one after, with
// the memory left: such a driver may end the process over it, and then the last line of the log says over what. The same is
// left in a file, which is gone once the driver is through: CompileCrashes, on the Java side, reads it at the next start.
// RADIANTE_COMPILE_CRASH=<part of a shader's name> plays a driver that ends the process over that shader.
void setCompilingMark(std::filesystem::path file);

class BuildNote {
  public:
    explicit BuildNote(std::string what);
    ~BuildNote();
    BuildNote(const BuildNote &) = delete;
    BuildNote &operator=(const BuildNote &) = delete;

  private:
    std::string what_;
    std::chrono::steady_clock::time_point start_;
};

// RADIANTE_PIPELINE_STATS: what the driver made of each compute shader, in the log (its instructions, its registers and the
// memory it spilled them to), on a device made with VK_KHR_pipeline_executable_properties.
bool pipelineStatsRequested();
void setPipelineStatsEnabled(bool enabled);
bool pipelineStatsEnabled();
void logPipelineStats(VkDevice device, VkPipeline pipeline, std::string_view what);

// There too, each kind of image the renderer makes, once, and what the GPU cannot do with it.
void noteImage(VkPhysicalDevice physicalDevice, VkFormat format, VkImageUsageFlags usage);

// There too, each pass as the first frames of a pipeline are recorded, for the same reason.
void noteFirstFrames(std::string_view pass);
void restartFirstFrames();

} // namespace gpu::diagnostics
