#include "prism/render/photo_mode.hpp"

#include "prism/render/buffers.hpp"
#include "prism/render/chunks.hpp"
#include "prism/render/entities.hpp"
#include "prism/render/exr_writer.hpp"
#include "prism/render/pipeline.hpp"
#include "prism/render/render_framework.hpp"
#include "prism/render/renderer.hpp"
#include "prism/render/world.hpp"
#include "prism/util/logging.hpp"

#include <glm/gtc/packing.hpp>

#include <algorithm>
#include <cmath>
#include <cstring>
#include <filesystem>

namespace {

bool matricesDiffer(const glm::mat4 &a, const glm::mat4 &b, float eps = 1e-5f) {
    for (int col = 0; col < 4; col++) {
        for (int row = 0; row < 4; row++) {
            if (std::fabs(a[col][row] - b[col][row]) > eps) return true;
        }
    }
    return false;
}

bool vec4Differ(const glm::vec4 &a, const glm::vec4 &b, float eps = 1e-5f) {
    return std::fabs(a.x - b.x) > eps || std::fabs(a.y - b.y) > eps || std::fabs(a.z - b.z) > eps ||
           std::fabs(a.w - b.w) > eps;
}

bool vec3Differ(const glm::vec3 &a, const glm::vec3 &b, float eps = 1e-5f) {
    return std::fabs(a.x - b.x) > eps || std::fabs(a.y - b.y) > eps || std::fabs(a.z - b.z) > eps;
}

uint8_t floatToByte(float value) {
    if (!std::isfinite(value)) return 0;
    const float clamped = std::clamp(value, 0.0f, 1.0f);
    return static_cast<uint8_t>(std::lround(clamped * 255.0f));
}

std::string pathToUtf8Log(const std::filesystem::path &path) {
    const std::u8string u8 = path.u8string();
    return std::string(reinterpret_cast<const char *>(u8.data()), u8.size());
}

std::u16string asciiToUtf16(std::string_view text) {
    std::u16string out;
    out.reserve(text.size());
    for (unsigned char c : text) out.push_back(static_cast<char16_t>(c));
    return out;
}

} // namespace

namespace {
// Moving a control used to throw the picture away and start from one frame, and with the lens open each ray of it left
// from a random point of the lens: the denoiser was handed another picture every frame, and all of the move was noise.
// So the lens stays closed while the camera moves, where the denoiser follows the view as it does in the game, and opens
// over a moment once it stands; and a change of the lens or the light lets the frames before it fade out instead.

// Frames the camera has to stand before the lens opens, and how many it takes to.
constexpr uint32_t kStandFrames = 3;
constexpr uint32_t kOpeningFrames = 14;
// While something changes the picture is the average of about this many frames.
constexpr uint32_t kFadingFrames = 12;
// After so many frames nothing worth seeing is left of what was before the change, and the samples start to count.
constexpr uint32_t kSettleFrames = 2 * kFadingFrames;
} // namespace

PhotoMode &PhotoMode::instance() {
    static PhotoMode photo;
    return photo;
}

PhotoMode::~PhotoMode() {
    // Framework::close() calls release() before process exit; if teardown reaches the static destructor abnormally,
    // detach rather than joining under the Windows loader lock.
    if (saveWorker_.joinable()) {
        {
            std::scoped_lock lock(saveMutex_);
            stopSaveWorker_ = true;
        }
        saveCv_.notify_all();
        saveWorker_.detach();
    }
}

void PhotoMode::setActive(bool active) {
    const bool previous = active_.exchange(active, std::memory_order_acq_rel);
    if (previous == active) return;

    {
        std::scoped_lock lock(mutex_);
        sampleCount_.store(0, std::memory_order_relaxed);
        resetRequested_.store(true, std::memory_order_relaxed);
        hasSceneState_ = false;
        convergedSlotFrames_ = 0;
        stillFrames_ = 0;
        unchangedFrames_ = 0;
        if (!active) {
            lens_ = glm::vec4(0.0f, 12.0f, 0.0f, 0.0f);
            hasExposureOverride_ = false;
            exposureBias_ = 0.0f;
            captureQueued_ = false;
            queuedPngPath_.clear();
            queuedExrPath_.clear();
            // Free Photo Mode's FP32 accumulation buffer and pipeline on exit; gpu::retire keeps the handles alive
            // until any in-flight command buffer finishes using them.
            accumImage_ = nullptr;
            pipeline_ = nullptr;
            tables_.clear();
            nextTable_ = 0;
        }
    }

    if (auto buffers = Renderer::instance().buffers(); buffers != nullptr) {
        buffers->setPhotoJitter(active);
        if (!active) buffers->setCameraLens(glm::vec4(0.0f));
    }
    Renderer::options.needRecreate = true;
}

void PhotoMode::setExposureOverride(bool enabled, float exposureBias) {
    std::scoped_lock lock(mutex_);
    hasExposureOverride_ = enabled;
    exposureBias_ = exposureBias;
}

bool PhotoMode::exposureOverride(float &outBias) const {
    std::scoped_lock lock(mutex_);
    if (!hasExposureOverride_) return false;
    outBias = exposureBias_;
    return true;
}

void PhotoMode::setLens(float apertureRadius, float focusDistance, int blades, float bladeRotation) {
    const glm::vec4 next(std::max(0.0f, apertureRadius), std::max(0.05f, focusDistance),
                         blades >= 3 ? static_cast<float>(blades) : 0.0f, bladeRotation);
    {
        std::scoped_lock lock(mutex_);
        if (glm::length(next - lens_) <= 1e-6f) return;
        lens_ = next;
    }
    // canSkipRayTracing hands it to the camera, as far open as it is.
    changePicture();
}

void PhotoMode::setTargetSamples(uint32_t targetSamples) {
    const uint32_t previous = targetSamples_.exchange(targetSamples, std::memory_order_relaxed);
    if (targetSamples > previous) {
        std::scoped_lock lock(mutex_);
        convergedSlotFrames_ = 0;
    }
}

void PhotoMode::setDenoise(bool denoise) {
    if (denoise_.exchange(denoise, std::memory_order_relaxed) == denoise) return;
    resetAccumulation();
    if (active()) Renderer::options.needRecreate = true;
}

void PhotoMode::setFullDetail(bool fullDetail) {
    if (fullDetail_.exchange(fullDetail, std::memory_order_relaxed) == fullDetail) return;
    resetAccumulation();
    if (active()) Renderer::options.needRecreate = true;
}

void PhotoMode::changePicture() {
    changeRequested_.store(true, std::memory_order_relaxed);
}

float PhotoMode::lensOpening() const {
    if (stillFrames_ <= kStandFrames) return 0.0f;
    const float t = std::min(1.0f, static_cast<float>(stillFrames_ - kStandFrames) / static_cast<float>(kOpeningFrames));
    return t * t * (3.0f - 2.0f * t);
}

bool PhotoMode::settled() const {
    const uint32_t opening = lens_.x > 0.0f ? kOpeningFrames : 0;
    return stillFrames_ >= kStandFrames + opening + kSettleFrames && unchangedFrames_ >= kSettleFrames;
}

void PhotoMode::resetAccumulation() {
    sampleCount_.store(0, std::memory_order_relaxed);
    resetRequested_.store(true, std::memory_order_relaxed);
    std::scoped_lock lock(mutex_);
    convergedSlotFrames_ = 0;
}

void PhotoMode::requestCapture(std::filesystem::path pngPath, std::filesystem::path exrPath, bool waitForTarget) {
    std::scoped_lock lock(mutex_);
    queuedPngPath_ = std::move(pngPath);
    queuedExrPath_ = std::move(exrPath);
    captureWaitForTarget_ = waitForTarget;
    captureQueued_ = !queuedPngPath_.empty() || !queuedExrPath_.empty();
    if (captureQueued_) {
        captureStatus_ = 1;
        captureMessage_.clear();
    } else if (captureStatus_ == 1 && pendingReadbacks_.empty()) {
        // Called off before the picture was taken.
        captureStatus_ = 0;
    }
}

int PhotoMode::pollCaptureStatus(std::u16string &outMessage) {
    std::scoped_lock lock(mutex_);
    const int status = captureStatus_;
    outMessage = captureMessage_;
    if (status == 2 || status < 0) {
        captureStatus_ = 0;
        captureMessage_.clear();
    }
    return status;
}

PhotoMode::SceneChange PhotoMode::checkSceneChangedAndUpdate() {
    auto buffers = Renderer::instance().buffers();
    if (buffers == nullptr) return SceneChange::None;
    const gpu::Data::WorldUBO ubo = buffers->lastWrittenWorldUniform();
    const gpu::Data::SkyUBO sky = buffers->lastWrittenSkyUniform();
    const glm::dvec3 pos(ubo.cameraPos.x, ubo.cameraPos.y, ubo.cameraPos.z);
    const uint64_t chunkGeoVersion = Chunks::geometryVersion();
    const glm::vec4 brightness(ubo.sunBrightness, ubo.moonBrightness, ubo.emissionBrightness, ubo.heldLightBrightness);

    auto storeState = [&]() {
        hasSceneState_ = true;
        lastEffectedView_ = ubo.cameraEffectedViewMat;
        lastProj_ = ubo.cameraProjMat;
        lastCameraPos_ = pos;
        lastChunkGeometryVersion_ = chunkGeoVersion;
        lastSkyType_ = ubo.skyType;
        lastSunDirection_ = sky.sunDirection;
        lastRainGradient_ = sky.rainGradient;
        lastHeldMainPos_ = ubo.heldLightPos;
        lastHeldOffPos_ = ubo.offHandLightPos;
        lastBrightness_ = brightness;
        for (size_t i = 0; i < PRISM_PACK_PARAM_COUNT; i++) lastPackParams_[i] = ubo.packParams[i];
    };

    if (!hasSceneState_) {
        storeState();
        return SceneChange::View;
    }

    const glm::dvec3 delta = pos - lastCameraPos_;
    bool packChanged = false;
    for (size_t i = 0; i < PRISM_PACK_PARAM_COUNT; i++) {
        if (vec4Differ(ubo.packParams[i], lastPackParams_[i])) {
            packChanged = true;
            break;
        }
    }
    const bool sunJumped = glm::dot(sky.sunDirection, sky.sunDirection) > 0.0f &&
                           glm::dot(lastSunDirection_, lastSunDirection_) > 0.0f &&
                           glm::dot(sky.sunDirection, lastSunDirection_) < 0.99985f;

    const bool view = glm::dot(delta, delta) > 1e-10 || matricesDiffer(ubo.cameraEffectedViewMat, lastEffectedView_) ||
                      matricesDiffer(ubo.cameraProjMat, lastProj_) || ubo.skyType != lastSkyType_;
    const bool light = chunkGeoVersion != lastChunkGeometryVersion_ || sunJumped ||
                       std::fabs(sky.rainGradient - lastRainGradient_) > 0.05f ||
                       vec4Differ(ubo.heldLightPos, lastHeldMainPos_) ||
                       vec4Differ(ubo.offHandLightPos, lastHeldOffPos_) || vec4Differ(brightness, lastBrightness_) ||
                       packChanged;
    if (view || light) storeState();
    return view ? SceneChange::View : light ? SceneChange::Light : SceneChange::None;
}

bool PhotoMode::canSkipRayTracing(uint32_t frameSlotCount) {
    // Keep background section batches progressing even after convergence so newly built chunks swap in and trigger a
    // clean re-accumulation instead of staying missing while RayTracingModule is paused.
    bool pendingImmediateBuilds = false;
    if (auto world = Renderer::instance().world(); world != nullptr) {
        if (auto chunks = world->chunks(); chunks != nullptr) {
            if (auto scheduler = chunks->chunkBuildScheduler(); scheduler != nullptr) {
                scheduler->tryCheckBatchesFinish();
                scheduler->tryScheduleBatches(scheduler->chunkBuildingBatchSize());
            }
            std::unique_lock<std::recursive_mutex> chunksLock(chunks->mutex());
            if (!chunks->importantBlasBuilds().empty()) pendingImmediateBuilds = true;
        }
        if (auto entities = world->entities(); entities != nullptr) {
            if (entities->blasBatch() != nullptr || !entities->staticBlasBatches().empty()) {
                pendingImmediateBuilds = true;
            }
        }
    }

    std::scoped_lock lock(mutex_);
    const SceneChange change = checkSceneChangedAndUpdate();
    const bool reset = resetRequested_.exchange(false, std::memory_order_relaxed);
    const bool changed = changeRequested_.exchange(false, std::memory_order_relaxed);
    const bool moved = reset || change == SceneChange::View;
    stillFrames_ = moved ? 0 : std::min(stillFrames_ + 1, 1u << 20);
    unchangedFrames_ = moved || changed || change == SceneChange::Light ? 0 : std::min(unchangedFrames_ + 1, 1u << 20);
    if (auto buffers = Renderer::instance().buffers(); buffers != nullptr) {
        // From the next frame on.
        glm::vec4 lens = lens_;
        lens.x *= lensOpening();
        buffers->setCameraLens(lens);
    }
    if (unchangedFrames_ == 0) {
        sampleCount_.store(0, std::memory_order_relaxed);
        convergedSlotFrames_ = 0;
        return false;
    }
    if (pendingImmediateBuilds) return false;
    const uint32_t target = targetSamples_.load(std::memory_order_relaxed);
    const uint32_t current = sampleCount_.load(std::memory_order_relaxed);
    if (target == 0 || current < target || accumImage_ == nullptr) return false;
    if (convergedSlotFrames_ < frameSlotCount) {
        convergedSlotFrames_++;
        return false;
    }
    return true;
}

bool PhotoMode::ensureResources(Framework &framework, uint32_t width, uint32_t height) {
    if (width == 0 || height == 0) return false;
    auto device = framework.device();
    auto vma = framework.vma();
    if (device == nullptr || vma == nullptr) return false;

    if (device_ != device) {
        accumImage_ = nullptr;
        pipeline_ = nullptr;
        tables_.clear();
        device_ = device;
        vma_ = vma;
    }

    if (pipeline_ == nullptr) {
        tables_.clear();
        tables_.reserve(kTableRing);
        for (size_t i = 0; i < kTableRing; i++) {
            gpu::DescriptorTableBuilder builder;
            auto &bindings = builder.beginDescriptorLayoutSet().beginDescriptorLayoutSetBinding();
            for (uint32_t binding = 0; binding < 3; binding++) {
                bindings.defineDescriptorLayoutSetBinding({
                    .binding = binding,
                    .descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_IMAGE,
                    .descriptorCount = 1,
                    .stageFlags = VK_SHADER_STAGE_COMPUTE_BIT,
                });
            }
            tables_.push_back(bindings.endDescriptorLayoutSetBinding()
                                  .endDescriptorLayoutSet()
                                  .definePushConstant({
                                      .stageFlags = VK_SHADER_STAGE_COMPUTE_BIT,
                                      .offset = 0,
                                      .size = sizeof(PushConstants),
                                  })
                                  .build(device_));
        }
        auto shader = gpu::Shader::create(device_, Renderer::folderPath / "shaders/world/photo/photo_accumulate_comp.spv");
        pipeline_ = gpu::ComputePipelineBuilder{}.defineShader(shader).definePipelineLayout(tables_[0]).build(device_);
    }

    if (accumImage_ == nullptr || accumImage_->width() != width || accumImage_->height() != height) {
        gpu::ImageDesc desc;
        desc.width = width;
        desc.height = height;
        desc.format = VK_FORMAT_R32G32B32A32_SFLOAT;
        desc.usage = VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_TRANSFER_SRC_BIT;
        accumImage_ = gpu::DeviceLocalImage::create(device_, vma_, desc);
        sampleCount_.store(0, std::memory_order_relaxed);
        convergedSlotFrames_ = 0;
        accumFilled_ = false;
    }
    return true;
}

void PhotoMode::recordAccumulate(Framework &framework,
                                 gpu::CommandBuffer &commandBuffer,
                                 const std::shared_ptr<gpu::DeviceLocalImage> &rtRadiance,
                                 const std::shared_ptr<gpu::DeviceLocalImage> &outAccumulated,
                                 bool tracedNewSample) {
    if (rtRadiance == nullptr || outAccumulated == nullptr) return;
    std::scoped_lock lock(mutex_);
    const uint32_t width = outAccumulated->width();
    const uint32_t height = outAccumulated->height();
    if (!ensureResources(framework, width, height)) return;

    const uint32_t target = targetSamples_.load(std::memory_order_relaxed);
    uint32_t current = sampleCount_.load(std::memory_order_relaxed);
    uint32_t shaderSampleIndex = 0;
    if (tracedNewSample) {
        if (stillFrames_ < kStandFrames || !accumFilled_) {
            // The view on the move, as the denoiser gives it.
            shaderSampleIndex = 1;
        } else if (!settled()) {
            shaderSampleIndex = std::min(stillFrames_ - kStandFrames + 2, kFadingFrames);
        } else if (target == 0 || current < target) {
            current++;
            sampleCount_.store(current, std::memory_order_relaxed);
            // On from the frames that faded in, which are a picture of this view already.
            shaderSampleIndex = kFadingFrames + current;
        }
        accumFilled_ = true;
    }

    commandBuffer.sync({
        {rtRadiance, gpu::ImageUsage::StorageRead, VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT},
        {accumImage_, gpu::ImageUsage::Storage, VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT, shaderSampleIndex == 1},
        {outAccumulated, gpu::ImageUsage::StorageWrite, VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT, true},
    });

    const auto &table = tables_[nextTable_];
    nextTable_ = (nextTable_ + 1) % tables_.size();
    table->bindImage(rtRadiance, VK_IMAGE_LAYOUT_GENERAL, 0, 0);
    table->bindImage(accumImage_, VK_IMAGE_LAYOUT_GENERAL, 0, 1);
    table->bindImage(outAccumulated, VK_IMAGE_LAYOUT_GENERAL, 0, 2);

    const PushConstants pc{
        .sampleIndex = shaderSampleIndex,
        .fireflyClamp = 64.0f,
    };
    VkCommandBuffer cmd = commandBuffer.vkCommandBuffer();
    vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, pipeline_->vkPipeline());
    vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, table->vkPipelineLayout(), 0,
                            static_cast<uint32_t>(table->descriptorSet().size()), table->descriptorSet().data(), 0,
                            nullptr);
    vkCmdPushConstants(cmd, table->vkPipelineLayout(), VK_SHADER_STAGE_COMPUTE_BIT, 0, sizeof(pc), &pc);
    vkCmdDispatch(cmd, (width + 15) / 16, (height + 15) / 16, 1);
}

void PhotoMode::recordCaptureIfReady(Framework &framework,
                                     gpu::CommandBuffer &commandBuffer,
                                     const std::shared_ptr<gpu::DeviceLocalImage> &finalOutput) {
    if (finalOutput == nullptr) return;
    std::scoped_lock lock(mutex_);
    if (!captureQueued_ || accumImage_ == nullptr) return;

    const uint32_t target = targetSamples_.load(std::memory_order_relaxed);
    const uint32_t current = sampleCount_.load(std::memory_order_relaxed);
    if (captureWaitForTarget_ && target > 0 && current < target) return;

    const uint32_t width = finalOutput->width();
    const uint32_t height = finalOutput->height();
    if (width == 0 || height == 0 || accumImage_->width() != width || accumImage_->height() != height) return;

    PendingReadback item;
    item.pngPath = std::move(queuedPngPath_);
    item.exrPath = std::move(queuedExrPath_);
    item.width = width;
    item.height = height;
    item.samples = current;
    captureQueued_ = false;
    queuedPngPath_.clear();
    queuedExrPath_.clear();

    VkBufferImageCopy region{};
    region.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    region.imageExtent = {width, height, 1};

    if (!item.pngPath.empty()) {
        const size_t pngBytes = static_cast<size_t>(width) * height * 4u * sizeof(uint16_t);
        item.pngBuffer =
            gpu::HostVisibleBuffer::create(framework.vma(), framework.device(), pngBytes, VK_BUFFER_USAGE_TRANSFER_DST_BIT);
        commandBuffer.sync({{finalOutput, gpu::ImageUsage::TransferSrc, VK_PIPELINE_STAGE_2_TRANSFER_BIT}});
        vkCmdCopyImageToBuffer(commandBuffer.vkCommandBuffer(), finalOutput->vkImage(),
                               VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, item.pngBuffer->vkBuffer(), 1, &region);
    }

    if (!item.exrPath.empty()) {
        const size_t exrBytes = static_cast<size_t>(width) * height * 4u * sizeof(float);
        item.exrBuffer =
            gpu::HostVisibleBuffer::create(framework.vma(), framework.device(), exrBytes, VK_BUFFER_USAGE_TRANSFER_DST_BIT);
        commandBuffer.sync({{accumImage_, gpu::ImageUsage::TransferSrc, VK_PIPELINE_STAGE_2_TRANSFER_BIT}});
        vkCmdCopyImageToBuffer(commandBuffer.vkCommandBuffer(), accumImage_->vkImage(),
                               VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, item.exrBuffer->vkBuffer(), 1, &region);
    }

    commandBuffer.memoryBarrier(VK_PIPELINE_STAGE_2_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT,
                                VK_PIPELINE_STAGE_2_HOST_BIT, VK_ACCESS_2_HOST_READ_BIT);

    pendingReadbacks_.push_back(std::move(item));
}

void PhotoMode::noteSubmitted(VkSemaphore timeline, uint64_t value) {
    std::scoped_lock lock(mutex_);
    for (PendingReadback &item : pendingReadbacks_) {
        if (!item.submitted) {
            item.submitted = true;
            item.timeline = timeline;
            item.timelineValue = value;
        }
    }
}

void PhotoMode::enqueueSaveJob(SaveJob &&job) {
    {
        std::scoped_lock lock(saveMutex_);
        if (stopSaveWorker_) {
            if (saveWorker_.joinable()) saveWorker_.join();
            stopSaveWorker_ = false;
        }
        if (!saveWorker_.joinable()) {
            saveWorker_ = std::thread(&PhotoMode::saveWorkerLoop, this);
        }
        saveQueue_.push_back(std::move(job));
    }
    saveCv_.notify_one();
}

namespace {

// Keeps the centred part of an RGBA image of `width` by `height` that is `cropW` by `cropH`.
template <typename T>
void cropRgba(std::vector<T> &pixels, uint32_t width, uint32_t height, uint32_t cropW, uint32_t cropH) {
    if (pixels.size() != static_cast<size_t>(width) * height * 4u) return;
    const uint32_t x0 = (width - cropW) / 2;
    const uint32_t y0 = (height - cropH) / 2;
    std::vector<T> out(static_cast<size_t>(cropW) * cropH * 4u);
    for (uint32_t y = 0; y < cropH; y++) {
        std::copy_n(pixels.data() + (static_cast<size_t>(y0 + y) * width + x0) * 4u, static_cast<size_t>(cropW) * 4u,
                    out.data() + static_cast<size_t>(y) * cropW * 4u);
    }
    pixels = std::move(out);
}

} // namespace

// The frame chosen in Photo Mode, cut out of the middle of the picture before it is written: the bars the screen
// shows are not in the file.
void PhotoMode::cropToAspect(SaveJob &job) {
    if (!(job.aspect > 0.0f) || job.width == 0 || job.height == 0) return;
    const float screen = static_cast<float>(job.width) / static_cast<float>(job.height);
    uint32_t cropW = job.width;
    uint32_t cropH = job.height;
    if (job.aspect > screen) {
        cropH = std::max(1u, static_cast<uint32_t>(std::lround(static_cast<float>(job.width) / job.aspect)));
    } else {
        cropW = std::max(1u, static_cast<uint32_t>(std::lround(static_cast<float>(job.height) * job.aspect)));
    }
    if (cropW == job.width && cropH == job.height) return;
    cropRgba(job.pngHalfRgba, job.width, job.height, cropW, cropH);
    cropRgba(job.exrFloatRgba, job.width, job.height, cropW, cropH);
    job.width = cropW;
    job.height = cropH;
}

void PhotoMode::saveWorkerLoop() {
    while (true) {
        SaveJob job;
        {
            std::unique_lock lock(saveMutex_);
            saveCv_.wait(lock, [&] { return stopSaveWorker_ || !saveQueue_.empty(); });
            if (saveQueue_.empty()) {
                return;
            }
            job = std::move(saveQueue_.front());
            saveQueue_.pop_front();
        }

        int finalStatus = 2;
        std::u16string message;
        // An exception leaving this thread would end the game (std::terminate): the buffers of an 8K picture, a path
        // the file system refuses. It fails the capture instead.
        try {
            cropToAspect(job);
            const size_t pixelCount = static_cast<size_t>(job.width) * job.height;

            if (!job.pngPath.empty() && job.pngHalfRgba.size() == pixelCount * 4u) {
                std::vector<uint8_t> rgba(pixelCount * 4u, 255);
                // RenderPearl keeps its main render target bottom-up and flips vertically on present; flip here too so
                // saved PNGs and EXRs have row 0 at the top of the frame.
                for (uint32_t y = 0; y < job.height; y++) {
                    const uint32_t srcY = job.height - 1u - y;
                    for (uint32_t x = 0; x < job.width; x++) {
                        const size_t srcIdx = (static_cast<size_t>(srcY) * job.width + x) * 4u;
                        const size_t dstIdx = (static_cast<size_t>(y) * job.width + x) * 4u;
                        rgba[dstIdx + 0u] = floatToByte(glm::unpackHalf1x16(job.pngHalfRgba[srcIdx + 0u]));
                        rgba[dstIdx + 1u] = floatToByte(glm::unpackHalf1x16(job.pngHalfRgba[srcIdx + 1u]));
                        rgba[dstIdx + 2u] = floatToByte(glm::unpackHalf1x16(job.pngHalfRgba[srcIdx + 2u]));
                        rgba[dstIdx + 3u] = 255;
                    }
                }
                const std::string err = exr_writer::writeRgbaPngFile(job.pngPath, job.width, job.height, rgba.data());
                if (!err.empty()) {
                    finalStatus = -1;
                    message = u"could not write " + job.pngPath.filename().u16string();
                } else {
                    message = job.pngPath.filename().u16string();
                    radiante::out() << "[PhotoMode] saved PNG " << pathToUtf8Log(job.pngPath) << " (" << job.width
                                    << "x" << job.height << ", " << job.samples << " samples)" << std::endl;
                }
            }

            if (finalStatus > 0 && !job.exrPath.empty() && job.exrFloatRgba.size() == pixelCount * 4u) {
                const std::string err =
                    exr_writer::writeHalfRgbExrFile(job.exrPath, job.width, job.height, job.exrFloatRgba.data(), true);
                if (!err.empty()) {
                    finalStatus = -1;
                    message = asciiToUtf16(err);
                } else {
                    if (!message.empty()) message += u" + ";
                    message += job.exrPath.filename().u16string();
                    radiante::out() << "[PhotoMode] saved EXR " << pathToUtf8Log(job.exrPath) << " (" << job.width
                                    << "x" << job.height << ", " << job.samples << " samples)" << std::endl;
                }
            }

        } catch (const std::exception &e) {
            finalStatus = -1;
            message = asciiToUtf16(std::string("could not save the picture: ") + e.what());
        }

        std::scoped_lock lock(mutex_);
        captureStatus_ = finalStatus;
        captureMessage_ = std::move(message);
    }
}

void PhotoMode::stopAndJoinSaveWorker() {
    std::thread worker;
    {
        std::scoped_lock lock(saveMutex_);
        if (!saveWorker_.joinable()) return;
        stopSaveWorker_ = true;
        worker = std::move(saveWorker_);
    }
    saveCv_.notify_all();
    worker.join();
    {
        std::scoped_lock lock(saveMutex_);
        stopSaveWorker_ = false;
    }
}

void PhotoMode::flushPendingCapture(bool waitAll) {
    std::vector<PendingReadback> ready;
    std::shared_ptr<gpu::Device> device;
    {
        std::scoped_lock lock(mutex_);
        if (pendingReadbacks_.empty() || device_ == nullptr) return;
        device = device_;
        if (waitAll) {
            ready.swap(pendingReadbacks_);
        } else {
            auto it = pendingReadbacks_.begin();
            while (it != pendingReadbacks_.end()) {
                if (!it->submitted) {
                    ++it;
                    continue;
                }
                bool done = false;
                if (it->timeline != VK_NULL_HANDLE) {
                    uint64_t completed = 0;
                    if (vkGetSemaphoreCounterValue(device->vkDevice(), it->timeline, &completed) == VK_SUCCESS &&
                        completed >= it->timelineValue) {
                        done = true;
                    }
                }
                if (done) {
                    ready.push_back(std::move(*it));
                    it = pendingReadbacks_.erase(it);
                } else {
                    ++it;
                }
            }
            if (ready.empty()) return;
        }
    }

    if (waitAll) {
        vkDeviceWaitIdle(device->vkDevice());
    }

    // Copy mapped readback memory on the render thread so VMA HostVisibleBuffers are released here, then hand pixel
    // conversion, PNG compression, EXR encoding and disk I/O off to the background save thread.
    for (PendingReadback &item : ready) {
        const size_t pixelCount = static_cast<size_t>(item.width) * item.height;
        SaveJob job;
        job.pngPath = std::move(item.pngPath);
        job.exrPath = std::move(item.exrPath);
        job.width = item.width;
        job.height = item.height;
        job.samples = item.samples;
        job.aspect = captureAspect_.load(std::memory_order_relaxed);

        if (!job.pngPath.empty() && item.pngBuffer != nullptr && item.pngBuffer->mappedPtr() != nullptr) {
            job.pngHalfRgba.resize(pixelCount * 4u);
            std::memcpy(job.pngHalfRgba.data(), item.pngBuffer->mappedPtr(),
                        job.pngHalfRgba.size() * sizeof(uint16_t));
        }
        if (!job.exrPath.empty() && item.exrBuffer != nullptr && item.exrBuffer->mappedPtr() != nullptr) {
            job.exrFloatRgba.resize(pixelCount * 4u);
            std::memcpy(job.exrFloatRgba.data(), item.exrBuffer->mappedPtr(), job.exrFloatRgba.size() * sizeof(float));
        }
        item.pngBuffer = nullptr;
        item.exrBuffer = nullptr;

        enqueueSaveJob(std::move(job));
    }
}

void PhotoMode::release() {
    flushPendingCapture(true);
    stopAndJoinSaveWorker();
    active_.store(false, std::memory_order_release);
    sampleCount_.store(0, std::memory_order_relaxed);
    std::scoped_lock lock(mutex_);
    lens_ = glm::vec4(0.0f, 12.0f, 0.0f, 0.0f);
    hasSceneState_ = false;
    convergedSlotFrames_ = 0;
    captureQueued_ = false;
    queuedPngPath_.clear();
    queuedExrPath_.clear();
    accumImage_ = nullptr;
    pipeline_ = nullptr;
    tables_.clear();
    nextTable_ = 0;
    vma_ = nullptr;
    device_ = nullptr;
}
