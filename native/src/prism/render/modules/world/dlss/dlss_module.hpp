#pragma once

#include "common/shared.hpp"
#include "common/singleton.hpp"
#include "prism/all_extern.hpp"
#include "prism/gpu/gpu.hpp"

#include "prism/render/modules/world/dlss/dlss_wrapper.hpp"
#include "prism/render/modules/world/upscaler_common.hpp"
#include "prism/render/modules/world/world_module.hpp"

#include <array>
#include <atomic>
#include <cstdint>
#include <filesystem>
#include <future>
#include <memory>
#include <mutex>
#include <string>
#include <string_view>
#include <vector>

class Framework;
class FrameworkContext;
class WorldPipeline;
struct WorldModuleContext;

struct DLSSModuleContext;

/**
 * The NVIDIA module of the world pipeline. With ray reconstruction on, DLSS_RR denoises and upscales in one step and
 * the G-buffer inputs matter; with it off, plain DLSS only upscales a picture Flux has already cleaned, and wants
 * nothing but colour, depth and motion vectors. Either way first-hit depth, motion vectors and normal/roughness are
 * brought to the output size for the modules after it.
 */
class DLSSModule : public WorldModule, public SharedObject<DLSSModule> {
    friend DLSSModuleContext;

  public:
    constexpr static std::string_view NAME = "render_pipeline.module.dlss.name";
    constexpr static uint32_t inputImageNum = 8;
    constexpr static uint32_t outputImageNum = 4;

    // The place of each image in the module's input and output lists (modules/dlss.yaml).
    enum Input : uint32_t {
        Radiance,
        DiffuseAlbedo,
        SpecularAlbedo,
        NormalRoughness,
        MotionVector,
        LinearDepth,
        SpecularHitDepth,
        FirstHitDepth,
    };
    enum Output : uint32_t {
        Processed,
        UpscaledFirstHitDepth,
        UpscaledMotionVector,
        UpscaledNormalRoughness,
    };

    // NGX is one per process: set up when the modules are collected, shared with frame generation, shut down when the
    // pipeline closes.
    static bool initNGXContext();
    static void deinitNGXContext();
    // Waits for it while it is still starting.
    static std::shared_ptr<NgxContext> ngxContext();
    // Whether NGX offers Ray Reconstruction here, as initNGXContext found; NGX may offer super resolution alone.
    static bool rayReconstructionAvailable() {
        return rayReconstructionAvailable_;
    }
    // The same for plain super resolution: NVIDIA's driver may bring Ray Reconstruction's library and not this one's.
    static bool superResolutionAvailable() {
        return superResolutionAvailable_;
    }

    // Whether something of DLSS was withdrawn because NVIDIA's library said that this driver is too old for it.
    static bool driverTooOld() {
        return driverTooOld_;
    }

    DLSSModule() = default;

    void init(std::shared_ptr<Framework> framework, std::shared_ptr<WorldPipeline> worldPipeline);

    bool setOrCreateInputImages(std::vector<std::shared_ptr<gpu::DeviceLocalImage>> &images,
                                std::vector<VkFormat> &formats,
                                uint32_t frameIndex) override;
    bool setOrCreateOutputImages(std::vector<std::shared_ptr<gpu::DeviceLocalImage>> &images,
                                 std::vector<VkFormat> &formats,
                                 uint32_t frameIndex) override;

    void setAttributes(int attributeCount, std::vector<std::string> &attributeKVs) override;

    void build() override;

    std::vector<std::shared_ptr<WorldModuleContext>> &contexts() override;

    void bindTexture(std::shared_ptr<gpu::Sampler> sampler,
                     std::shared_ptr<gpu::DeviceLocalImage> image,
                     int index) override;

    void preClose() override;

  private:
    struct Frame {
        std::array<std::shared_ptr<gpu::DeviceLocalImage>, inputImageNum> inputs;
        std::array<std::shared_ptr<gpu::DeviceLocalImage>, outputImageNum> outputs;
        // The storage images of the three upscale passes, and of the bias mask pass.
        std::shared_ptr<gpu::DescriptorTable> upscaleTable;
        // Ray Reconstruction's bias mask, at the render size: copied out of the specular albedo guide's alpha.
        std::shared_ptr<gpu::DeviceLocalImage> biasMask;
        // The motion vectors Ray Reconstruction is given: those pixels whose history is to go point off the screen
        // (shaders/world/upscaler/bias_mask.comp).
        std::shared_ptr<gpu::DeviceLocalImage> denoiserMotion;
        // The frame's depth, on its way to lastDepth_.
        std::shared_ptr<gpu::DeviceLocalImage> keptDepth;
    };

    // Picks the mode DLSS runs and the size the world is rendered at, for the current output size.
    void chooseRenderSize();

    // Starts NGX with the graphics driver's DLSS, or with the files a player put in the custom folder, and asks what it offers.
    static bool startNgx(bool &lasting);
    // The same with the libraries of one folder; those of the driver where that has none. An answer that will be the same
    // at the next start sets lasting; anything else that went wrong (no room, a folder that cannot be made) does not.
    static bool
    startNgx(const std::filesystem::path &libraries, bool &rayReconstruction, bool &superResolution, bool &lasting);
    static void closeNgx();
    // Takes a feature that could not be made, or drew nothing for several frames in a row, off the offer: the pipeline
    // then goes on without it (PipelineCompile.goOnWithoutUpscaler). For good, until the driver or the player's files change, where
    // the driver is too old for the library.
    static void withdraw(bool rayReconstruction, NVSDK_NGX_Result why);
    // The version of the Ray Reconstruction library that came with the graphics driver ("310.9.0"); empty without one.
    static std::string driverVersion();
    static void waitForNgx();

    static std::shared_ptr<NgxContext> ngxContext_;
    static std::mutex ngxStartMutex_;
    static std::future<void> ngxStart_; // NGX starting beside the game
    // Written by the thread NGX starts on, read by the game.
    static std::atomic<bool> rayReconstructionAvailable_;
    static std::atomic<bool> superResolutionAvailable_;
    static std::atomic<bool> driverTooOld_;
    static std::atomic<bool> customLibraries_; // NGX runs those of the player's folder

    VkExtent2D lastTraced_{}; // the size of what is in lastDepth_
    uint32_t emptyFrames_ = 0; // frames in a row NGX refused to draw

    bool rayReconstruction_ = true;
    // Share of the output size to render at (0-1); 0 leaves it to the mode.
    float renderScale_ = 0.0f;
    NVSDK_NGX_PerfQuality_Value mode_ = NVSDK_NGX_PerfQuality_Value_Balanced;
    // The mode actually run at the current size; differs from mode_ where a size floor applies.
    NVSDK_NGX_PerfQuality_Value effectiveMode_ = NVSDK_NGX_PerfQuality_Value_Balanced;

    NgxContext::SupportedSizes supportedSizes_{};
    // The output size the render size was chosen for; every frame of a build has the same.
    bool renderSizeChosen_ = false;
    VkExtent2D renderSizeFor_{};
    uint32_t inputWidth_ = 0;
    uint32_t inputHeight_ = 0;
    uint32_t outputWidth_ = 0;
    uint32_t outputHeight_ = 0;

    std::vector<Frame> frames_;

    std::shared_ptr<DlssRR> dlss_;
    std::shared_ptr<DlssSR> dlssSR_;
    // Frames since the pipeline was built, counted up to the few that drop DLSS's history.
    uint32_t framesSinceBuild_ = 0;
    // The camera's position the frame before, to drop the history after a teleport (see the reset in the frame).
    glm::dvec3 lastCamera_{0.0};
    bool lastCameraKnown_ = false;

    // First-hit depth, motion vectors, normal/roughness: the order the passes run in.
    std::array<std::shared_ptr<gpu::ComputePipeline>, 3> upscalePipelines_;
    std::shared_ptr<gpu::ComputePipeline> biasMaskPipeline_;
    // The depth of the frame before, whichever of the frames in flight that was.
    std::shared_ptr<gpu::DeviceLocalImage> lastDepth_;

    std::vector<std::shared_ptr<WorldModuleContext>> contexts_;
};

struct DLSSModuleContext : public WorldModuleContext, SharedObject<DLSSModuleContext> {
    std::weak_ptr<DLSSModule> dLSSModule;

    // input
    std::shared_ptr<gpu::DeviceLocalImage> hdrImage;
    std::shared_ptr<gpu::DeviceLocalImage> diffuseAlbedoImage;
    std::shared_ptr<gpu::DeviceLocalImage> specularAlbedoImage;
    std::shared_ptr<gpu::DeviceLocalImage> normalRoughnessImage;
    std::shared_ptr<gpu::DeviceLocalImage> motionVectorImage;
    std::shared_ptr<gpu::DeviceLocalImage> linearDepthImage;
    std::shared_ptr<gpu::DeviceLocalImage> specularHitDepthImage;
    std::shared_ptr<gpu::DeviceLocalImage> firstHitDepthImage;

    // output
    std::shared_ptr<gpu::DeviceLocalImage> processedImage;
    std::shared_ptr<gpu::DeviceLocalImage> biasMaskImage;
    std::shared_ptr<gpu::DeviceLocalImage> denoiserMotionImage;
    std::shared_ptr<gpu::DeviceLocalImage> keptDepthImage;
    std::shared_ptr<gpu::DeviceLocalImage> upscaledFirstHitDepthImage;
    std::shared_ptr<gpu::DeviceLocalImage> upscaledMotionVectorImage;
    std::shared_ptr<gpu::DeviceLocalImage> upscaledNormalRoughnessImage;
    std::shared_ptr<gpu::DescriptorTable> motionDescriptorTable;

    DLSSModuleContext(std::shared_ptr<FrameworkContext> frameworkContext,
                      std::shared_ptr<WorldPipelineContext> worldPipelineContext,
                      std::shared_ptr<DLSSModule> dLSSModule);

    void render() override;
};
