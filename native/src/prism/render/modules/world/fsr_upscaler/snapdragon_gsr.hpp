#pragma once

#include "prism/gpu/gpu.hpp"

#include <array>
#include <cstdint>
#include <memory>
#include <vector>

class Framework;

namespace prism {

// Qualcomm's Snapdragon Game Super Resolution 2 (extern/snapdragon-gsr): the FSR module's upscaler where FidelityFX is not
// built in, as on Android. It takes what FSR takes and costs a phone a fraction of it: two compute passes, one over the
// render size and one over the display size, after a small one that measures how bright the picture is.
class SnapdragonGsr {
  public:
    struct Frame {
        std::shared_ptr<gpu::DeviceLocalImage> color;         // linear radiance
        std::shared_ptr<gpu::DeviceLocalImage> depth;         // 0 at the near plane, 1 at the far one
        std::shared_ptr<gpu::DeviceLocalImage> motionVectors; // in pixels, to where a point was
        std::shared_ptr<gpu::DeviceLocalImage> output;
        glm::vec2 jitter = glm::vec2(0.0f); // FSR's convention: the opposite of the offset the rays are traced with
        float tanHalfFovHorizontal = 1.0f;
        glm::mat4 viewProjection = glm::mat4(1.0f); // relative to the camera
        glm::dvec3 cameraPosition = glm::dvec3(0.0);
        bool reset = false; // the camera jumped: the history is dropped
    };

    SnapdragonGsr(Framework &framework, uint32_t renderWidth, uint32_t renderHeight, uint32_t displayWidth,
                  uint32_t displayHeight, uint32_t frameCount);

    // Records the upscale; the output is left in GENERAL.
    void record(gpu::CommandBuffer &commandBuffer, uint32_t frameIndex, const Frame &frame);

  private:
    VkExtent2D renderSize_;
    VkExtent2D displaySize_;
    std::shared_ptr<gpu::Sampler> linear_;
    std::shared_ptr<gpu::Sampler> nearest_;
    // Between the two passes, and the upscaled picture so far: written and read in turns.
    std::shared_ptr<gpu::DeviceLocalImage> motionDepthClip_;
    std::shared_ptr<gpu::DeviceLocalImage> packedColor_;
    std::shared_ptr<gpu::DeviceLocalBuffer> level_; // what the colours are packed around (sgsr2_meter.comp)
    std::array<std::shared_ptr<gpu::DeviceLocalImage>, 2> history_;
    std::array<std::shared_ptr<gpu::DeviceLocalImage>, 2> near_; // how near the nearest thing at a pixel is, in turns too
    // One of each per frame in flight: what they name changes from frame to frame.
    std::vector<std::shared_ptr<gpu::DescriptorTable>> meterTables_;
    std::vector<std::shared_ptr<gpu::DescriptorTable>> convertTables_;
    std::vector<std::shared_ptr<gpu::DescriptorTable>> upscaleTables_;
    std::shared_ptr<gpu::ComputePipeline> meter_;
    std::shared_ptr<gpu::ComputePipeline> convert_;
    std::shared_ptr<gpu::ComputePipeline> upscale_;
    uint32_t turn_ = 0;
    bool historyKept_ = false;
    glm::mat4 lastViewProjection_ = glm::mat4(0.0f);
    glm::dvec3 lastCameraPosition_ = glm::dvec3(0.0);
};

} // namespace prism
