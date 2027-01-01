#include "prism/render/traced_size.hpp"
#include "prism/render/modules/world/dlss/dlss_module.hpp"
#include "prism/render/modules/world/dlss/ngx_answers.hpp"

#include "prism/render/buffers.hpp"
#include "prism/render/pipeline.hpp"
#include "prism/render/render_framework.hpp"
#include "prism/render/renderer.hpp"
#include "prism/util/logging.hpp"

#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <filesystem>
#include <iterator>
#include <span>
#include <stdexcept>
#include <system_error>

#ifdef _WIN32
#    ifndef NOMINMAX
#        define NOMINMAX
#    endif
#    include <windows.h>
#    pragma comment(lib, "version.lib")
#endif

std::shared_ptr<NgxContext> DLSSModule::ngxContext_ = nullptr;
std::mutex DLSSModule::ngxStartMutex_;
std::future<void> DLSSModule::ngxStart_;
std::atomic<bool> DLSSModule::rayReconstructionAvailable_ = false;
std::atomic<bool> DLSSModule::superResolutionAvailable_ = false;
std::atomic<bool> DLSSModule::driverTooOld_ = false;
std::atomic<bool> DLSSModule::customLibraries_ = false;

namespace {

constexpr std::string_view kRayReconstructionAttribute = "render_pipeline.module.dlss.attribute.ray_reconstruction";
constexpr std::string_view kRenderScaleAttribute = "render_pipeline.module.dlss.attribute.render_scale";
constexpr std::string_view kModeAttribute = "render_pipeline.module.dlss.attribute.mode";
constexpr std::string_view kTrue = "render_pipeline.true";

struct ModeValue {
    std::string_view name;
    NVSDK_NGX_PerfQuality_Value mode;
};

constexpr ModeValue kModes[] = {
    {"render_pipeline.module.dlss.attribute.mode.ultra_performance", NVSDK_NGX_PerfQuality_Value_UltraPerformance},
    {"render_pipeline.module.dlss.attribute.mode.performance", NVSDK_NGX_PerfQuality_Value_MaxPerf},
    {"render_pipeline.module.dlss.attribute.mode.balanced", NVSDK_NGX_PerfQuality_Value_Balanced},
    {"render_pipeline.module.dlss.attribute.mode.quality", NVSDK_NGX_PerfQuality_Value_MaxQuality},
    {"render_pipeline.module.dlss.attribute.mode.dlaa", NVSDK_NGX_PerfQuality_Value_DLAA},
};

// Ray Reconstruction at Ultra Performance hangs the GPU a few frames in when the render resolution it picks is tiny:
// at an 854x480 window (a 285x160 render) the device is lost within seconds, while the same render size at
// Performance, and Ultra Performance from 1280x720 up (427x240), both run. NGX still reports the tiny size as
// supported, so the floor is ours.
constexpr uint32_t kMinRayReconstructionHeight = 240;

// The first frames after a build ask DLSS to drop its history: the images it accumulates from start out as whatever
// memory they were given, and blending with that left pink and green blotches over the world for seconds after a
// settings change or a window resize.
constexpr uint32_t kHistoryResetFrames = 3;

constexpr VkImageUsageFlags kInputUsage =
    VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;

// So many frames in a row without a picture, and DLSS is given up.
constexpr uint32_t kMostEmptyFrames = 10;

// The usage of each output the module makes itself. The processed image always comes from the module after it.
constexpr std::array<VkImageUsageFlags, DLSSModule::outputImageNum> kOutputUsage = {
    0,
    VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT |
        VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT,
    VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_SAMPLED_BIT,
    VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_SAMPLED_BIT,
};

// The passes that bring first-hit depth, motion vectors and normal/roughness to the output size, in the order they
// run. They share one set of storage images: first-hit depth in and out at bindings 0 and 1, motion vectors at 2 and
// 4, normal/roughness at 5 and 6.
constexpr std::array<const char *, 3> kUpscaleShaders = {
    "shaders/world/upscaler/upscale_first_hit_depth_comp.spv",
    "shaders/world/upscaler/upscale_motion_vector_comp.spv",
    "shaders/world/upscaler/upscale_normal_roughness_comp.spv",
};
// The bias mask pass reads the motion vectors at 2, the specular albedo guide at 3, the depth at 9 and the last frame's
// at 10, and writes the mask at 7, Ray Reconstruction's motion vectors at 8 and the depth for the next frame at 11.
constexpr std::array<uint32_t, 12> kUpscaleBindings = {0, 1, 2, 4, 5, 6, 3, 7, 8, 9, 10, 11};
constexpr const char *kBiasMaskShader = "shaders/world/upscaler/bias_mask_comp.spv";

std::shared_ptr<gpu::DescriptorTable> makeUpscaleTable(const std::shared_ptr<gpu::Device> &device) {
    gpu::DescriptorTableBuilder builder;
    auto &set = builder.beginDescriptorLayoutSet().beginDescriptorLayoutSetBinding();
    for (uint32_t binding : kUpscaleBindings) {
        set.defineDescriptorLayoutSetBinding({
            .binding = binding,
            .descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_IMAGE,
            .descriptorCount = 1,
            .stageFlags = VK_SHADER_STAGE_COMPUTE_BIT,
        });
    }
    set.endDescriptorLayoutSetBinding().endDescriptorLayoutSet().definePushConstant({
        .stageFlags = VK_SHADER_STAGE_COMPUTE_BIT,
        .offset = 0,
        .size = sizeof(MotionUpscalePushConstants),
    });
    return builder.build(device);
}

// DLSS is told a mode even at a custom render scale: the one whose own render size is nearest suits its tuning best.
NVSDK_NGX_PerfQuality_Value modeForScale(float scale) {
    if (scale >= 0.995f) return NVSDK_NGX_PerfQuality_Value_DLAA;
    if (scale >= 0.62f) return NVSDK_NGX_PerfQuality_Value_MaxQuality;
    if (scale >= 0.54f) return NVSDK_NGX_PerfQuality_Value_Balanced;
    if (scale >= 0.40f) return NVSDK_NGX_PerfQuality_Value_MaxPerf;
    return NVSDK_NGX_PerfQuality_Value_UltraPerformance;
}

} // namespace

namespace {
// What NGX offers here, as an earlier start found it (ngx_answers.hpp).
constexpr std::string_view kNgxQuestion = "dlss";
constexpr std::string_view kRayReconstruction = "ray_reconstruction";
constexpr std::string_view kSuperResolution = "super_resolution";
constexpr std::string_view kBoth = "ray_reconstruction super_resolution";
constexpr std::string_view kNothing = "nothing";

// What this driver is too old for, of the libraries in the custom folder and of its own. NGX offers them all the same and
// only refuses when they are made.
std::string tooOldQuestion(bool custom, bool rayReconstruction) {
    return std::string(custom ? "custom " : "driver ") +
           std::string(rayReconstruction ? kRayReconstruction : kSuperResolution) + " too old";
}

bool tooOld(bool custom, bool rayReconstruction) {
    return ngx_answers::get(tooOldQuestion(custom, rayReconstruction)).has_value();
}
} // namespace

void DLSSModule::withdraw(bool rayReconstruction, NVSDK_NGX_Result why) {
    (rayReconstruction ? rayReconstructionAvailable_ : superResolutionAvailable_) = false;
    // What the driver was already found too old for stays known: Ray Reconstruction goes first and plain DLSS after it.
    std::vector<std::string> stillTooOld;
    for (const bool custom : {false, true}) {
        for (const bool feature : {false, true}) {
            if (tooOld(custom, feature)) stillTooOld.push_back(tooOldQuestion(custom, feature));
        }
    }
    ngx_answers::forget();
    for (const std::string &question : stillTooOld) ngx_answers::put(question, "yes");
    if (why != NVSDK_NGX_Result_FAIL_OutOfDate) return; // it may work at the next start
    driverTooOld_ = true;
    ngx_answers::put(tooOldQuestion(customLibraries_, rayReconstruction), "yes");
    radiante::err() << "[DLSS] the graphics driver is too old for "
                    << (rayReconstruction ? "this Ray Reconstruction" : "this DLSS")
                    << "; it is not tried again until the driver or the files in radiante/dlss-custom change" << std::endl;
}

bool DLSSModule::initNGXContext() {
    waitForNgx();
    const auto kept = ngx_answers::get(kNgxQuestion);
    if (kept == kNothing) return false;
    if (!kept.has_value()) {
        bool lasting = false;
        if (startNgx(lasting)) return true;
        // A GPU or a driver without DLSS has none until it is another one. Whatever else went wrong may not at the next
        // start, nor may files of the player's own: there it is asked again.
        const bool known = tooOld(true, true) || tooOld(true, false);
        if (lasting && (!ngx_answers::librariesPresent() || known)) ngx_answers::put(kNgxQuestion, kNothing);
        return false;
    }

    // Known from before: NGX starts beside the game, which goes on to its window, and whoever needs it waits for it
    // (ngxContext()). By the time a world opens it has long been ready.
    rayReconstructionAvailable_ = *kept == kRayReconstruction || *kept == kBoth;
    superResolutionAvailable_ = *kept == kSuperResolution || *kept == kBoth;
    ngxStart_ = std::async(std::launch::async, [expected = *kept] {
        bool lasting = false;
        const bool started = startNgx(lasting);
        if (started && ngx_answers::get(kNgxQuestion) == expected) return;
        radiante::err() << "[DLSS] NGX does not offer what it did at the last start"
                        << std::endl;
        ngx_answers::forget();
    });
    return true;
}

void DLSSModule::waitForNgx() {
    std::scoped_lock lock(ngxStartMutex_);
    if (ngxStart_.valid()) ngxStart_.get();
}

std::shared_ptr<NgxContext> DLSSModule::ngxContext() {
    waitForNgx();
    return ngxContext_;
}

std::string DLSSModule::driverVersion() {
#ifdef _WIN32
    // NGX itself is a library of the driver, in the driver's folder, with what comes with it in a folder beside it.
    const HMODULE ngx = GetModuleHandleW(L"_nvngx.dll");
    std::array<wchar_t, 1024> path{};
    if (ngx == nullptr) return {};
    const DWORD length = GetModuleFileNameW(ngx, path.data(), static_cast<DWORD>(path.size()));
    if (length == 0 || length >= path.size()) return {};
    const std::filesystem::path library =
        std::filesystem::path(path.data()).parent_path() / "ngx-builtins" / "nvngx_dlssd.dll";

    const DWORD size = GetFileVersionInfoSizeW(library.c_str(), nullptr);
    if (size == 0) return {};
    std::vector<std::byte> data(size);
    VS_FIXEDFILEINFO *info = nullptr;
    UINT infoSize = 0;
    if (!GetFileVersionInfoW(library.c_str(), 0, size, data.data()) ||
        !VerQueryValueW(data.data(), L"\\", reinterpret_cast<void **>(&info), &infoSize) || info == nullptr) {
        return {};
    }
    return std::to_string(HIWORD(info->dwFileVersionMS)) + "." + std::to_string(LOWORD(info->dwFileVersionMS)) + "." +
           std::to_string(HIWORD(info->dwFileVersionLS));
#else
    return {};
#endif
}

bool DLSSModule::startNgx(bool &lasting) {
    bool rayReconstruction = false;
    bool superResolution = false;
    // DLSS is the graphics driver's. A player may put other versions of NVIDIA's libraries in the custom folder (docs/en/
    // upscalers.md), and NGX prefers a library in the folder it is given over the driver's: without any it is given an
    // empty one.
    bool started = false;
    if (ngx_answers::librariesPresent()) {
        customLibraries_ = true;
        started = startNgx(ngx_answers::customFolder(), rayReconstruction, superResolution, lasting);
        if (started) {
            radiante::out() << "[DLSS] using the libraries in " << "radiante/dlss-custom" << std::endl;
        } else {
            radiante::err() << "[DLSS] the libraries in " << "radiante/dlss-custom"
                            << " do not work here; the graphics driver's are used" << std::endl;
        }
    }
    if (!started) {
        customLibraries_ = false;
        started = startNgx(Renderer::folderPath / "cache" / "ngx", rayReconstruction, superResolution, lasting);
        if (started) {
            const std::string version = driverVersion();
            radiante::out() << "[DLSS] using the graphics driver's" << (version.empty() ? "" : " (" + version + ")") << std::endl;
        }
    }
    rayReconstructionAvailable_ = started && rayReconstruction;
    superResolutionAvailable_ = started && superResolution;
    if (!started) return false;
    ngx_answers::put(kNgxQuestion, !superResolution ? kRayReconstruction : !rayReconstruction ? kSuperResolution : kBoth);
    return true;
}

void DLSSModule::closeNgx() {
    if (ngxContext_ == nullptr) return;
    ngxContext_->deinit();
    ngxContext_ = nullptr;
}

bool DLSSModule::startNgx(const std::filesystem::path &dlssPath,
                          bool &rayReconstruction,
                          bool &superResolution,
                          bool &lasting) {
    lasting = false;
    std::error_code ec;
    std::filesystem::create_directories(dlssPath, ec);
    if (ec) {
        // NGX would find neither its libraries nor a place for its logs: the module is left out.
        radiante::err() << "Failed to create directory: " << ec.message() << std::endl;
        return false;
    }

    auto framework = Renderer::instance().framework();
    if (framework == nullptr) return false;

    ngxContext_ = NgxContext::create();
    NgxContext::NgxInitInfo initInfo{};
    initInfo.instance = framework->instance();
    initInfo.physicalDevice = framework->physicalDevice();
    initInfo.device = framework->device();
    initInfo.applicationPath = dlssPath;
    const NVSDK_NGX_Result result = ngxContext_->init(initInfo);
    if (result != NVSDK_NGX_Result_Success) {
        lasting = result == NVSDK_NGX_Result_FAIL_FeatureNotSupported || result == NVSDK_NGX_Result_FAIL_OutOfDate;
        ngxContext_ = nullptr;
        return false;
    }

    // Either feature is enough to keep NGX: a GPU may offer plain upscaling without Ray Reconstruction.
    rayReconstruction =
        ngxContext_->queryDlssRRAvailable() == NVSDK_NGX_Result_Success && !tooOld(customLibraries_, true);
    superResolution =
        ngxContext_->queryDlssSRAvailable() == NVSDK_NGX_Result_Success && !tooOld(customLibraries_, false);
    if (!rayReconstruction && !superResolution) {
        lasting = true;
        closeNgx();
        return false;
    }
    return true;
}

void DLSSModule::deinitNGXContext() {
    waitForNgx();
    closeNgx();
    rayReconstructionAvailable_ = false;
    superResolutionAvailable_ = false;
}

void DLSSModule::init(std::shared_ptr<Framework> framework, std::shared_ptr<WorldPipeline> worldPipeline) {
    WorldModule::init(framework, worldPipeline);
    // Everything the module does from here on is NGX's.
    waitForNgx();
    frames_.resize(framework->swapchain()->imageCount());
    dlss_ = DlssRR::create();
    dlssSR_ = DlssSR::create();
}

bool DLSSModule::setOrCreateInputImages(std::vector<std::shared_ptr<gpu::DeviceLocalImage>> &images,
                                        std::vector<VkFormat> &formats,
                                        uint32_t frameIndex) {
    auto framework = framework_.lock();
    if (framework == nullptr || ngxContext_ == nullptr) return false;
    if (images.size() != inputImageNum || formats.size() != inputImageNum || frameIndex >= frames_.size()) {
        return false;
    }

    if (!renderSizeChosen_ || renderSizeFor_.width != outputWidth_ || renderSizeFor_.height != outputHeight_) {
        chooseRenderSize();
    }
    if (inputWidth_ == 0 || inputHeight_ == 0) {
        radiante::err() << "[DLSS] no render size for " << outputWidth_ << "x" << outputHeight_ << std::endl;
        return false;
    }

    Frame &frame = frames_[frameIndex];
    for (uint32_t i = 0; i < inputImageNum; i++) {
        if (images[i] == nullptr) {
            // Guides only Ray Reconstruction reads, which nothing connects to super resolution.
            const bool unread = !rayReconstruction_ &&
                                (i == DiffuseAlbedo || i == SpecularAlbedo || i == SpecularHitDepth);
            images[i] = gpu::DeviceLocalImage::create(framework->device(), framework->vma(), false,
                                                      unread ? 1 : inputWidth_, unread ? 1 : inputHeight_, 1, formats[i],
                                                      kInputUsage);
        } else if (images[i]->width() != inputWidth_ || images[i]->height() != inputHeight_) {
            return false;
        }
        frame.inputs[i] = images[i];
    }
    return true;
}

bool DLSSModule::setOrCreateOutputImages(std::vector<std::shared_ptr<gpu::DeviceLocalImage>> &images,
                                         std::vector<VkFormat> &formats,
                                         uint32_t frameIndex) {
    auto framework = framework_.lock();
    if (framework == nullptr || ngxContext_ == nullptr) return false;
    if (images.size() != outputImageNum || formats.size() != outputImageNum || frameIndex >= frames_.size() ||
        images[Processed] == nullptr) {
        return false;
    }

    outputWidth_ = images[Processed]->width();
    outputHeight_ = images[Processed]->height();

    Frame &frame = frames_[frameIndex];
    for (uint32_t i = 0; i < outputImageNum; i++) {
        if (images[i] == nullptr) {
            images[i] = gpu::DeviceLocalImage::create(framework->device(), framework->vma(), false, outputWidth_,
                                                      outputHeight_, 1, formats[i], kOutputUsage[i]);
        } else if (images[i]->width() != outputWidth_ || images[i]->height() != outputHeight_) {
            return false;
        }
        frame.outputs[i] = images[i];
    }
    return true;
}

void DLSSModule::chooseRenderSize() {
    renderSizeChosen_ = true;
    renderSizeFor_ = {outputWidth_, outputHeight_};

    effectiveMode_ = renderScale_ > 0.0f ? modeForScale(renderScale_) : mode_;
    NgxContext::QuerySizeInfo query{.outputSize = {outputWidth_, outputHeight_}, .quality = effectiveMode_};
    // A failed query leaves the sizes as they were.
    if (rayReconstruction_) {
        ngxContext_->querySupportedDlssInputSizes(query, supportedSizes_);
    } else {
        ngxContext_->querySupportedDlssSRInputSizes(query, supportedSizes_);
    }
    radiante::out() << "DLSS sizes:" << std::endl;
    radiante::out() << "\tminSize: [" << supportedSizes_.minSize.width << ", " << supportedSizes_.minSize.height << "]"
                    << std::endl;
    radiante::out() << "\tmaxSize: [" << supportedSizes_.maxSize.width << ", " << supportedSizes_.maxSize.height << "]"
                    << std::endl;
    radiante::out() << "\toptimalSize: [" << supportedSizes_.optimalSize.width << ", "
                    << supportedSizes_.optimalSize.height << "]" << std::endl;

    if (rayReconstruction_ && effectiveMode_ == NVSDK_NGX_PerfQuality_Value_UltraPerformance &&
        supportedSizes_.optimalSize.height < kMinRayReconstructionHeight) {
        radiante::out() << "[DLSS] Ultra Performance would render at " << supportedSizes_.optimalSize.width << "x"
                        << supportedSizes_.optimalSize.height << "; using Performance at this window size"
                        << std::endl;
        effectiveMode_ = NVSDK_NGX_PerfQuality_Value_MaxPerf;
        query.quality = effectiveMode_;
        ngxContext_->querySupportedDlssInputSizes(query, supportedSizes_);
    }

    inputWidth_ = supportedSizes_.optimalSize.width;
    inputHeight_ = supportedSizes_.optimalSize.height;
    if (renderScale_ > 0.0f && renderScale_ < 0.995f && outputWidth_ > 0 && outputHeight_ > 0) {
        float scale = renderScale_;
        // The same floor: Ray Reconstruction loses the device on very small renders.
        if (rayReconstruction_) {
            scale = std::max(scale,
                             static_cast<float>(kMinRayReconstructionHeight) / static_cast<float>(outputHeight_));
        }
        scale = std::min(scale, 1.0f);
        inputWidth_ = std::max(1u, static_cast<uint32_t>(std::lround(static_cast<float>(outputWidth_) * scale)));
        inputHeight_ = std::max(1u, static_cast<uint32_t>(std::lround(static_cast<float>(outputHeight_) * scale)));
        radiante::out() << "[DLSS] custom render scale " << scale << ": " << inputWidth_ << "x" << inputHeight_
                        << std::endl;
    }

    // The least NGX takes for this mode; as low as its floor for Ray Reconstruction, and no lower.
    VkExtent2D least = supportedSizes_.minSize;
    if (rayReconstruction_ && least.height > 0 && least.height < kMinRayReconstructionHeight) {
        least = {inputWidth_ * kMinRayReconstructionHeight / std::max(inputHeight_, 1u), kMinRayReconstructionHeight};
    }
    traced_size::allow(least);
}

void DLSSModule::setAttributes(int attributeCount, std::vector<std::string> &attributeKVs) {
    const size_t count = std::min(static_cast<size_t>(std::max(attributeCount, 0)), attributeKVs.size() / 2);
    for (size_t i = 0; i < count; i++) {
        const std::string &key = attributeKVs[2 * i];
        const std::string &value = attributeKVs[2 * i + 1];
        if (key == kRayReconstructionAttribute) {
            rayReconstruction_ = value == kTrue;
        } else if (key == kRenderScaleAttribute) {
            const float percent = std::stof(value);
            renderScale_ = percent > 0.0f ? std::clamp(percent / 100.0f, 0.20f, 1.0f) : 0.0f;
        } else if (key == kModeAttribute) {
            for (const ModeValue &mode : kModes) {
                if (value == mode.name) {
                    mode_ = mode.mode;
                    break;
                }
            }
        }
    }
}

void DLSSModule::build() {
    framesSinceBuild_ = 0;

    auto framework = framework_.lock();
    auto worldPipeline = worldPipeline_.lock();
    auto device = framework->device();
    const uint32_t frameCount = framework->swapchain()->imageCount();

    radiante::out() << "[DLSS] creating " << (rayReconstruction_ ? "ray reconstruction" : "super resolution")
                    << " at " << inputWidth_ << "x" << inputHeight_ << " -> " << outputWidth_ << "x" << outputHeight_
                    << std::endl;

    const VkExtent2D inputSize{inputWidth_, inputHeight_};
    const VkExtent2D outputSize{outputWidth_, outputHeight_};
    // RADIANTE_DLSS_FAILS: as if NGX refused, when it is made (create, or old for a driver too old for it, or old_rr for one
    // too old for Ray Reconstruction alone) or every frame (frames).
    const char *fails = std::getenv("RADIANTE_DLSS_FAILS");
    const std::string_view failing = fails == nullptr ? "" : fails;
    NVSDK_NGX_Result made = NVSDK_NGX_Result_Fail;
    if (failing == "old" || (failing == "old_rr" && rayReconstruction_)) {
        made = NVSDK_NGX_Result_FAIL_OutOfDate;
    } else if (failing == "create") {
        // Nothing is made.
    } else if (rayReconstruction_) {
        made = ngxContext_->initDlssRR({.inputSize = inputSize, .outputSize = outputSize, .quality = effectiveMode_},
                                       framework->mainCommandPool(), dlss_);
    } else {
        made = ngxContext_->initDlssSR({.inputSize = inputSize, .outputSize = outputSize, .quality = effectiveMode_},
                                       framework->mainCommandPool(), dlssSR_);
    }

    if (!(rayReconstruction_ ? dlss_->ready() : dlssSR_->ready())) {
        // NGX offered it and cannot make it (a driver older than the library, no memory left). A frame would show whatever
        // was in the picture's memory, so the build fails, and as this is no longer offered the game goes on with the next
        // best upscaler (PipelineBuild.leaveMissingUpscaler).
        withdraw(rayReconstruction_, made);
        throw std::runtime_error("DLSS could not be started");
    }

    std::array<std::shared_ptr<gpu::Shader>, kUpscaleShaders.size()> shaders;
    for (size_t i = 0; i < shaders.size(); i++) {
        shaders[i] = gpu::Shader::create(device, (Renderer::folderPath / kUpscaleShaders[i]).string());
    }

    lastDepth_ = gpu::DeviceLocalImage::create(device, framework->vma(), false, rayReconstruction_ ? inputWidth_ : 1,
                                               rayReconstruction_ ? inputHeight_ : 1, 1,
                                               VK_FORMAT_R16_SFLOAT,
                                               VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT);

    // A frame's images never change after the build, so its set is written once, here.
    // These three are Ray Reconstruction's alone.
    const uint32_t guideWidth = rayReconstruction_ ? inputWidth_ : 1;
    const uint32_t guideHeight = rayReconstruction_ ? inputHeight_ : 1;
    for (uint32_t i = 0; i < frameCount; i++) {
        Frame &frame = frames_[i];
        frame.biasMask = gpu::DeviceLocalImage::create(device, framework->vma(), false, guideWidth, guideHeight, 1,
                                                       VK_FORMAT_R8_UNORM,
                                                       VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_SAMPLED_BIT);
        frame.denoiserMotion = gpu::DeviceLocalImage::create(device, framework->vma(), false, guideWidth, guideHeight,
                                                             1, VK_FORMAT_R16G16_SFLOAT,
                                                             VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_SAMPLED_BIT);
        frame.keptDepth = gpu::DeviceLocalImage::create(device, framework->vma(), false, guideWidth, guideHeight, 1,
                                                        VK_FORMAT_R16_SFLOAT,
                                                        VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT);
        frame.upscaleTable = makeUpscaleTable(device);
        frame.upscaleTable->bindImage(frame.inputs[FirstHitDepth], VK_IMAGE_LAYOUT_GENERAL, 0, 0)
            ->bindImage(frame.outputs[UpscaledFirstHitDepth], VK_IMAGE_LAYOUT_GENERAL, 0, 1)
            ->bindImage(frame.inputs[MotionVector], VK_IMAGE_LAYOUT_GENERAL, 0, 2)
            ->bindImage(frame.inputs[SpecularAlbedo], VK_IMAGE_LAYOUT_GENERAL, 0, 3)
            ->bindImage(frame.outputs[UpscaledMotionVector], VK_IMAGE_LAYOUT_GENERAL, 0, 4)
            ->bindImage(frame.inputs[NormalRoughness], VK_IMAGE_LAYOUT_GENERAL, 0, 5)
            ->bindImage(frame.outputs[UpscaledNormalRoughness], VK_IMAGE_LAYOUT_GENERAL, 0, 6)
            ->bindImage(frame.biasMask, VK_IMAGE_LAYOUT_GENERAL, 0, 7)
            ->bindImage(frame.denoiserMotion, VK_IMAGE_LAYOUT_GENERAL, 0, 8)
            ->bindImage(frame.inputs[LinearDepth], VK_IMAGE_LAYOUT_GENERAL, 0, 9)
            ->bindImage(lastDepth_, VK_IMAGE_LAYOUT_GENERAL, 0, 10)
            ->bindImage(frame.keptDepth, VK_IMAGE_LAYOUT_GENERAL, 0, 11);
    }
    for (size_t i = 0; i < upscalePipelines_.size(); i++) {
        upscalePipelines_[i] = gpu::ComputePipelineBuilder{}
                                   .defineShader(shaders[i])
                                   .definePipelineLayout(frames_[0].upscaleTable)
                                   .build(device);
    }
    biasMaskPipeline_ = gpu::ComputePipelineBuilder{}
                            .defineShader(gpu::Shader::create(device, (Renderer::folderPath / kBiasMaskShader).string()))
                            .definePipelineLayout(frames_[0].upscaleTable)
                            .build(device);

    contexts_.resize(frameCount);
    for (uint32_t i = 0; i < frameCount; i++) {
        contexts_[i] =
            DLSSModuleContext::create(framework->contexts()[i], worldPipeline->contexts()[i], shared_from_this());
    }
}

std::vector<std::shared_ptr<WorldModuleContext>> &DLSSModule::contexts() {
    return contexts_;
}

void DLSSModule::bindTexture(std::shared_ptr<gpu::Sampler>, std::shared_ptr<gpu::DeviceLocalImage>, int) {}

void DLSSModule::preClose() {
    if (dlss_ != nullptr) dlss_->deinit();
    if (dlssSR_ != nullptr) dlssSR_->deinit();
}

DLSSModuleContext::DLSSModuleContext(std::shared_ptr<FrameworkContext> frameworkContext,
                                     std::shared_ptr<WorldPipelineContext> worldPipelineContext,
                                     std::shared_ptr<DLSSModule> dlssModule)
    : WorldModuleContext(frameworkContext, worldPipelineContext), dLSSModule(dlssModule) {
    const DLSSModule::Frame &frame = dlssModule->frames_[frameworkContext->frameIndex];
    hdrImage = frame.inputs[DLSSModule::Radiance];
    diffuseAlbedoImage = frame.inputs[DLSSModule::DiffuseAlbedo];
    specularAlbedoImage = frame.inputs[DLSSModule::SpecularAlbedo];
    normalRoughnessImage = frame.inputs[DLSSModule::NormalRoughness];
    motionVectorImage = frame.inputs[DLSSModule::MotionVector];
    linearDepthImage = frame.inputs[DLSSModule::LinearDepth];
    specularHitDepthImage = frame.inputs[DLSSModule::SpecularHitDepth];
    firstHitDepthImage = frame.inputs[DLSSModule::FirstHitDepth];
    processedImage = frame.outputs[DLSSModule::Processed];
    biasMaskImage = frame.biasMask;
    denoiserMotionImage = frame.denoiserMotion;
    keptDepthImage = frame.keptDepth;
    upscaledFirstHitDepthImage = frame.outputs[DLSSModule::UpscaledFirstHitDepth];
    upscaledMotionVectorImage = frame.outputs[DLSSModule::UpscaledMotionVector];
    upscaledNormalRoughnessImage = frame.outputs[DLSSModule::UpscaledNormalRoughness];
    motionDescriptorTable = frame.upscaleTable;
}

void DLSSModuleContext::render() {
    auto context = frameworkContext.lock();
    auto module = dLSSModule.lock();
    if (context == nullptr || module == nullptr) return;
    const std::shared_ptr<gpu::CommandBuffer> &cmd = context->worldCommandBuffer;
    const VkExtent2D traced = traced_size::now();

    // NGX records work of its own on these: the General use waits for whatever wrote them and makes the next use
    // wait for all of NGX's work. The specular hit distance, last, is a guide only Ray Reconstruction reads.
    const gpu::ImageUse ngxImages[] = {
        {hdrImage, gpu::ImageUsage::General},
        {diffuseAlbedoImage, gpu::ImageUsage::General},
        {specularAlbedoImage, gpu::ImageUsage::General},
        {normalRoughnessImage, gpu::ImageUsage::General},
        {motionVectorImage, gpu::ImageUsage::General},
        {linearDepthImage, gpu::ImageUsage::General},
        {processedImage, gpu::ImageUsage::General},
        {specularHitDepthImage, gpu::ImageUsage::General},
    };
    const size_t ngxImageCount = module->rayReconstruction_ ? std::size(ngxImages) : std::size(ngxImages) - 1;

    // The camera of this frame, as the CPU wrote it for the shaders.
    const auto worldUniforms = Renderer::instance().buffers()->worldUniformBuffer();
    const auto *ubo =
        worldUniforms == nullptr ? nullptr : static_cast<const gpu::Data::WorldUBO *>(worldUniforms->mappedPtr());

    // Ray Reconstruction's bias mask, out of the specular albedo guide's alpha, and its motion vectors, before NGX
    // reads any of them.
    const VkExtent2D last = module->lastTraced_.width > 0 ? module->lastTraced_ : traced;
    const bool resized = last.width != traced.width || last.height != traced.height;
    module->lastTraced_ = traced;
    if (module->rayReconstruction_ && biasMaskImage != nullptr && module->biasMaskPipeline_ != nullptr) {
        constexpr VkPipelineStageFlags2 compute = VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT;
        cmd->sync({
            {motionVectorImage, gpu::ImageUsage::StorageRead, compute},
            {specularAlbedoImage, gpu::ImageUsage::StorageRead, compute},
            {biasMaskImage, gpu::ImageUsage::StorageWrite, compute},
            {denoiserMotionImage, gpu::ImageUsage::StorageWrite, compute},
            {linearDepthImage, gpu::ImageUsage::StorageRead, compute},
            {module->lastDepth_, gpu::ImageUsage::StorageRead, compute},
            {keptDepthImage, gpu::ImageUsage::StorageWrite, compute},
        });
        // The pass has no use for the scale; the camera's travel since the last frame goes in its place, with the pixels
        // a block spans at a distance of one, which tell how far that travel shifts what is near.
        float cameraTravel = 0.0f;
        if (ubo != nullptr && module->lastCameraKnown_) {
            cameraTravel = static_cast<float>(glm::length(
                glm::dvec3(ubo->cameraPos.x, ubo->cameraPos.y, ubo->cameraPos.z) - module->lastCamera_));
        }
        const float pixelsPerBlock =
            ubo == nullptr ? 0.0f : std::abs(ubo->cameraProjMat[1][1]) * 0.5f * static_cast<float>(traced.height);
        const MotionUpscalePushConstants size{cameraTravel, pixelsPerBlock, traced.width, traced.height, last.width, last.height};
        upscaler::recordPass(*cmd, motionDescriptorTable, module->biasMaskPipeline_, size, traced.width,
                             traced.height);
        cmd->sync({
            {keptDepthImage, gpu::ImageUsage::TransferSrc},
            {module->lastDepth_, gpu::ImageUsage::TransferDst, 0, true},
        });
        const VkImageCopy whole{
            .srcSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1},
            .dstSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1},
            .extent = {traced.width, traced.height, 1},
        };
        vkCmdCopyImage(cmd->vkCommandBuffer(), keptDepthImage->vkImage(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                       module->lastDepth_->vkImage(), VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &whole);
        cmd->sync({
            {biasMaskImage, gpu::ImageUsage::General},
            {denoiserMotionImage, gpu::ImageUsage::General},
        });
    }
    cmd->sync(std::span(ngxImages).first(ngxImageCount));

    if (ubo != nullptr) {
        const bool starting = module->framesSinceBuild_ < kHistoryResetFrames;
        if (starting) module->framesSinceBuild_++;
        // A teleport, a respawn or a change of dimension: what DLSS kept belongs to another place, and carried over
        // it smeared the last place across the new one for a moment. Only a jump no walk, sprint or flight makes
        // in one frame; turning the camera is left to the motion vectors, which DLSS follows.
        const glm::dvec3 camera(ubo->cameraPos.x, ubo->cameraPos.y, ubo->cameraPos.z);
        const bool teleported = module->lastCameraKnown_ && glm::length(camera - module->lastCamera_) > 8.0;
        module->lastCamera_ = camera;
        module->lastCameraKnown_ = true;
        const bool reset = starting || teleported || Renderer::instance().buffers()->heldLightHistoryReset();
        const glm::uvec2 renderSize{traced.width, traced.height};
        NVSDK_NGX_Result drawn = NVSDK_NGX_Result_Fail;

        if (module->rayReconstruction_) {
            DlssRR &dlss = *module->dlss_;
            if (dlss.ready()) {
                dlss.setResource(DlssRR::RESOURCE_COLOR_IN, hdrImage);
                dlss.setResource(DlssRR::RESOURCE_COLOR_OUT, processedImage);
                dlss.setResource(DlssRR::RESOURCE_DIFFUSE_ALBEDO, diffuseAlbedoImage);
                dlss.setResource(DlssRR::RESOURCE_SPECULAR_ALBEDO, specularAlbedoImage);
                dlss.setResource(DlssRR::RESOURCE_NORMALROUGHNESS, normalRoughnessImage);
                dlss.setResource(DlssRR::RESOURCE_MOTIONVECTOR, denoiserMotionImage);
                dlss.setResource(DlssRR::RESOURCE_LINEARDEPTH, linearDepthImage);
                dlss.setResource(DlssRR::RESOURCE_SPECULAR_HITDISTANCE, specularHitDepthImage);
                dlss.setResource(DlssRR::RESOURCE_BIAS_MASK, biasMaskImage);
                drawn = dlss.denoise(cmd, renderSize, ubo->cameraJitter, ubo->cameraEffectedViewMat, ubo->cameraProjMat,
                                     reset);
                if (resized && NVSDK_NGX_SUCCEED(drawn)) {
                    // On the first frame at another size Ray Reconstruction comes out darker and unsteady, and on the next
                    // it is itself again, with all its history. So that frame goes through it twice, the second time as
                    // one in which nothing moved, and the first picture is never seen.
                    cmd->sync(std::span(ngxImages).first(ngxImageCount));
                    drawn = dlss.denoise(cmd, renderSize, ubo->cameraJitter, ubo->cameraEffectedViewMat,
                                         ubo->cameraProjMat, false, 0.0f);
                }
            }
        } else {
            // Plain upscaling: the colour was already cleaned by Flux, and the G-buffer is none of its inputs.
            DlssSR &dlss = *module->dlssSR_;
            if (dlss.ready()) {
                dlss.setResource(DlssSR::RESOURCE_COLOR_IN, hdrImage);
                dlss.setResource(DlssSR::RESOURCE_COLOR_OUT, processedImage);
                dlss.setResource(DlssSR::RESOURCE_MOTIONVECTOR, motionVectorImage);
                dlss.setResource(DlssSR::RESOURCE_DEPTH, linearDepthImage);
                drawn = dlss.upscale(cmd, renderSize, ubo->cameraJitter, reset);
            }
        }
        static const bool refused = [] {
            const char *fails = std::getenv("RADIANTE_DLSS_FAILS");
            return fails != nullptr && std::string_view(fails) == "frames";
        }();
        if (NVSDK_NGX_FAILED(drawn) || refused) {
            // The traced picture stretched over the output: without it the frame shows what was in that memory before,
            // coloured rubbish or black.
            cmd->sync({{hdrImage, gpu::ImageUsage::TransferSrc}, {processedImage, gpu::ImageUsage::TransferDst, 0, true}});
            upscaler::blitScaled(*cmd, *hdrImage, *processedImage, traced);
            // Handed on as DLSS leaves them.
            cmd->sync({{hdrImage, gpu::ImageUsage::General}, {processedImage, gpu::ImageUsage::General}});
            if (++module->emptyFrames_ == kMostEmptyFrames) {
                radiante::err() << "[DLSS] no picture for " << kMostEmptyFrames << " frames; going on without it" << std::endl;
                DLSSModule::withdraw(module->rayReconstruction_, drawn);
            }
        } else {
            module->emptyFrames_ = 0;
        }
    }

    // The three upscale passes are independent of each other, so one barrier serves them all.
    constexpr VkPipelineStageFlags2 compute = VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT;
    cmd->sync({
        {firstHitDepthImage, gpu::ImageUsage::StorageRead, compute},
        {upscaledFirstHitDepthImage, gpu::ImageUsage::StorageWrite, compute},
        {motionVectorImage, gpu::ImageUsage::StorageRead, compute},
        {upscaledMotionVectorImage, gpu::ImageUsage::StorageWrite, compute},
        {normalRoughnessImage, gpu::ImageUsage::StorageRead, compute},
        {upscaledNormalRoughnessImage, gpu::ImageUsage::StorageWrite, compute},
    });
    upscaler::recordGuideUpscales(*cmd, motionDescriptorTable, module->upscalePipelines_[0],
                                  module->upscalePipelines_[1], module->upscalePipelines_[2], traced.width,
                                  traced.height, module->outputWidth_, module->outputHeight_);
}
