#pragma once

#include "prism/gpu/gpu.hpp"

#include <chrono>
#include <cstdint>
#include <memory>
#include <vector>

class Framework;
class WorldPipeline;

// With RADIANTE_IMAGE_PROBE set, what every image the pipeline's modules share holds, in the log every few seconds: the mean
// and the highest value of each channel and how many texels are not numbers, over the middle of the picture, and what the
// light meter tells the exposure. On a phone
// there is nothing else to look into a wrong picture with; the same lines from a PC say where the two part.
class ImageProbe {
  public:
    // At the end of the world's commands. Reads what this frame slot copied last time, whose frame is over by now.
    void record(Framework &framework, gpu::CommandBuffer &commandBuffer, WorldPipeline &pipeline, uint32_t frameIndex);

  private:
    struct Copy {
        uint32_t image;
        uint32_t width;
        uint32_t height;
        VkExtent2D full;
        VkFormat format;
        size_t offset;
    };
    struct Slot {
        std::shared_ptr<gpu::HostVisibleBuffer> buffer;
        std::vector<Copy> copies;
        size_t meter = 0; // where the light meter's two last vectors are (exposure.comp)
    };

    void report(Slot &slot);

    std::vector<Slot> slots_;
    std::chrono::steady_clock::time_point last_{};
    uint32_t reports_ = 0;
};
