#pragma once

#include "prism/all_extern.hpp"
#include "prism/gpu/gpu.hpp"

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

class Framework;

// The sky a resource pack draws (docs/dev/pack-sky.md), with a GLSL function of its own or as Minecraft draws it with the
// pack's shaders, of which Java hands over a picture (SkyCapture).
//
// The function is compiled here into a compute shader of its own, on a thread of its own, and never into the tracer: one
// that does not compile leaves the picture. Each frame the sky is put on the six faces of a cube, laid out three by
// two in one texture under an id Java hands out, from where the tracers read it (util/pack_sky.glsl). A last row holds its
// mean colour, by which the light it casts is measured.
class PackSky {
  public:
    enum class State : int { None = 0, Compiling = 1, Ready = 2, Failed = 3 };

    explicit PackSky(std::shared_ptr<Framework> framework);
    ~PackSky();
    PackSky(const PackSky &) = delete;
    PackSky &operator=(const PackSky &) = delete;

    // The whole shader's source, and the texture to draw into: `pixels` texels a face, RGBA16F, 3 * pixels wide and
    // 2 * pixels + 1 high. An empty source takes the sky away. Into the same texture, the shader there was draws on until
    // this one is ready, and stays if it fails. What a compile still running for another source finds is dropped.
    void setSource(std::string source, uint32_t textureId, uint32_t pixels);
    State state() const { return state_.load(std::memory_order_acquire); }
    std::string error();

    // What the next frame draws: the shader's work, kFunction or kPicture, or anything else for no sky; the function's arguments
    // but for the direction; and Minecraft's image with the picture, RGBA8 and `3 * pixels` by `2 * pixels`,
    // or null while the faces have it already.
    static constexpr int32_t kFunction = 0;
    static constexpr int32_t kMean = 1;
    static constexpr int32_t kPicture = 2;
    void setFrame(int32_t work, float signal, float seconds, const glm::vec3 &fog, VkImage picture);
    // Before anything of the frame reads the texture.
    void record(const std::shared_ptr<gpu::CommandBuffer> &commandBuffer);

  private:
    struct Constants {
        glm::vec4 fog;
        float signal;
        float seconds;
        int32_t pixels;
        int32_t work;
    };
    static_assert(sizeof(Constants) == 32);

    void compile(std::string source,
                 uint32_t generation,
                 std::shared_ptr<gpu::Device> device,
                 std::shared_ptr<gpu::DescriptorTable> table);

    std::weak_ptr<Framework> framework_;
    std::vector<std::thread> compilers_; // the last is the one that counts; the others are only still running
    std::atomic<State> state_{State::None};

    std::mutex mutex_; // what is below
    std::string error_;
    uint32_t generation_ = 0;
    std::shared_ptr<gpu::ComputePipeline> pipeline_;
    std::shared_ptr<gpu::DescriptorTable> table_;
    std::shared_ptr<gpu::DeviceLocalImage> faces_;
    std::shared_ptr<gpu::DeviceLocalImage> picture_; // a copy of Minecraft's, whose own the pack may take away any time
    VkImage minecraftPicture_ = VK_NULL_HANDLE;
    uint32_t textureId_ = 0;
    uint32_t pixels_ = 0;
    bool shown_ = false;
    Constants frame_{};
};
