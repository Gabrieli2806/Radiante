#include "prism/render/buffers.hpp"
#include "prism/gpu/device.hpp"

#include "prism/render/chunks.hpp"
#include "prism/render/entities.hpp"
#include "prism/render/hand_primary_bounds.hpp"
#include "prism/render/held_light_history.hpp"
#include "prism/render/render_framework.hpp"
#include "prism/render/renderer.hpp"
#include "prism/render/time_set.hpp"
#include "prism/render/world.hpp"

#include <algorithm>
#include <cmath>
#include <cstddef>
#include <stdexcept>

// The C++ layout must be the std140 one the shaders see: a size check alone missed offHandLightPos sitting 4 bytes
// early. BufferProxy.WORLD_UBO_SIZE on the Java side fills everything before packParams; the two must move together.
static_assert(offsetof(gpu::Data::WorldUBO, windTime) == 692); // BufferProxy.WIND_OFFSET
static_assert(offsetof(gpu::Data::WorldUBO, offHandLightPos) == 704);
static_assert(offsetof(gpu::Data::WorldUBO, packParams) == 736);
static_assert(offsetof(gpu::Data::WorldUBO, entityLightPad) == offsetof(gpu::Data::WorldUBO, entityLightCount) + 12);
static_assert(offsetof(gpu::Data::WorldUBO, cameraPosFloat) == 736 + 16 * PRISM_PACK_PARAM_COUNT + 32);
static_assert(sizeof(gpu::Data::WorldUBO) == 736 + 16 * PRISM_PACK_PARAM_COUNT + 48 + 64 + 16);
static_assert(offsetof(gpu::Data::SkyUBO, waterRippleControl) == 384);
static_assert(offsetof(gpu::Data::SkyUBO, snowPrintControl) == 912);
static_assert(sizeof(gpu::Data::SkyUBO) == 3552);

namespace {

// The light meter holds 256 samples of a vec4 (the cube root of the incident light per channel, and the sample's
// weight); one more with how much of a day it is (1 by day, 0 at night); one with the experimental Bedrock profile's
// meter state (exposure.comp); then that profile's history of each sample: 256 of the light accumulated and 256 of
// the surface it lies on.
constexpr size_t LIGHT_METER_BYTES = (256 + 1 + 1 + 256 + 256) * 4 * sizeof(float);

// HostVisibleBuffer::uploadToBuffer only reads from its source.
void write(gpu::HostVisibleBuffer &buffer, const void *src, size_t size, size_t offset = 0) {
    buffer.uploadToBuffer(const_cast<void *>(src), size, offset);
}

std::shared_ptr<gpu::HostVisibleBuffer> &ensureUniform(std::shared_ptr<gpu::HostVisibleBuffer> &buffer,
                                                       Framework &framework,
                                                       size_t size,
                                                       VkBufferUsageFlags usage) {
    if (buffer == nullptr) {
        buffer = gpu::HostVisibleBuffer::create(framework.vma(), framework.device(), size,
                                                usage | VK_BUFFER_USAGE_TRANSFER_DST_BIT);
    }
    return buffer;
}

uint32_t low32(VkDeviceAddress address) {
    return static_cast<uint32_t>(address & 0xffffffffull);
}

uint32_t high32(VkDeviceAddress address) {
    return static_cast<uint32_t>(address >> 32u);
}

// The radical inverse of `index` in `base`: its digits mirrored round the point, 0..1.
float radicalInverse(uint32_t index, uint32_t base) {
    float fraction = 1.0f;
    float result = 0.0f;
    while (index > 0) {
        fraction /= static_cast<float>(base);
        result += fraction * static_cast<float>(index % base);
        index /= base;
    }
    return result;
}

// Point `index` of the Halton (2, 3) sequence, each coordinate worked out on its own. The loop it replaced stopped
// when the base 3 digits ran out and cut the base 2 coordinate short: in 72 frames the jitter took 16 horizontal
// positions in a pixel instead of 72, so the upscalers, which build their detail out of those positions, had a
// quarter as many to build it from across the picture as down it.
glm::vec2 halton(uint32_t index) {
    return glm::vec2(radicalInverse(index, 2), radicalInverse(index, 3));
}

// How many jitter positions the camera goes round before it starts over: NVIDIA asks for at least 8 times the area
// scale (72 at Ultra Performance's third of the size); more costs nothing, and a cycle keeps the index small.
constexpr uint32_t kJitterPhases = 128;

// Martin Roberts's R2 low-discrepancy 2D sequence: never repeats over thousands of samples, for Photo Mode's
// progressive accumulation past kJitterPhases.
glm::vec2 r2Jitter(size_t index) {
    const double n = static_cast<double>(index + 1);
    const double x = std::fmod(0.5 + 0.7548776662466927 * n, 1.0);
    const double y = std::fmod(0.5 + 0.5698402909980532 * n, 1.0);
    return glm::vec2(static_cast<float>(x), static_cast<float>(y));
}

VkBufferMemoryBarrier2 bufferBarrier(VkBuffer buffer,
                                     uint32_t queueFamily,
                                     VkPipelineStageFlags2 srcStages,
                                     VkAccessFlags2 srcAccess,
                                     VkPipelineStageFlags2 dstStages,
                                     VkAccessFlags2 dstAccess) {
    VkBufferMemoryBarrier2 barrier{VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER_2};
    barrier.srcStageMask = srcStages;
    barrier.srcAccessMask = srcAccess;
    barrier.dstStageMask = dstStages;
    barrier.dstAccessMask = dstAccess;
    barrier.srcQueueFamilyIndex = queueFamily;
    barrier.dstQueueFamilyIndex = queueFamily;
    barrier.buffer = buffer;
    barrier.offset = 0;
    barrier.size = VK_WHOLE_SIZE;
    return barrier;
}

void recordBarriers(VkCommandBuffer commandBuffer, const std::vector<VkBufferMemoryBarrier2> &barriers) {
    VkDependencyInfo dependency{VK_STRUCTURE_TYPE_DEPENDENCY_INFO};
    dependency.dependencyFlags = VK_DEPENDENCY_BY_REGION_BIT;
    dependency.bufferMemoryBarrierCount = static_cast<uint32_t>(barriers.size());
    dependency.pBufferMemoryBarriers = barriers.data();
    vkCmdPipelineBarrier2(commandBuffer, &dependency);
}

} // namespace

Buffers::Buffers(std::shared_ptr<Framework> framework) : framework_(framework) {
    const uint32_t frames = framework->swapchain()->imageCount();
    uniforms_.resize(frames);

    // Before the first frame there is no previous one: its camera is the identity.
    lastWorld_.cameraViewMat = glm::mat4(1.0f);
    lastWorld_.cameraEffectedViewMat = glm::mat4(1.0f);
    lastWorld_.cameraProjMat = glm::mat4(1.0f);
    lastWorld_.cameraViewMatInv = glm::mat4(1.0f);
    lastWorld_.cameraEffectedViewMatInv = glm::mat4(1.0f);
    lastWorld_.cameraProjMatInv = glm::mat4(1.0f);

    seedEngine_.seed(std::random_device{}());
}

std::shared_ptr<Framework> Buffers::framework() const {
    auto framework = framework_.lock();
    if (framework == nullptr) throw std::logic_error("Buffers used after the renderer closed");
    return framework;
}

uint32_t Buffers::currentFrame() const {
    return framework()->safeAcquireCurrentContext()->frameIndex;
}

void Buffers::performQueuedUpload() {
    auto framework = this->framework();
    auto context = framework->safeAcquireCurrentContext();
    const uint32_t queueFamily = framework->physicalDevice()->mainQueueIndex();
    const std::shared_ptr<gpu::CommandBuffer> &commandBuffer = context->uploadCommandBuffer;

    std::scoped_lock lock(mutex_);
    if (importantUploads_.empty()) return;

    // Earlier transfers out of these buffers finish before they are overwritten.
    uploadBarriers_.clear();
    for (const auto &upload : importantUploads_) {
        uploadBarriers_.push_back(bufferBarrier(upload.buffer->vkBuffer(), queueFamily, VK_PIPELINE_STAGE_2_TRANSFER_BIT,
                                                VK_ACCESS_2_MEMORY_READ_BIT, VK_PIPELINE_STAGE_2_TRANSFER_BIT,
                                                VK_ACCESS_2_MEMORY_WRITE_BIT));
    }
    recordBarriers(commandBuffer->vkCommandBuffer(), uploadBarriers_);

    for (const auto &upload : importantUploads_) {
        if (upload.bytes > 0) {
            upload.buffer->uploadToBuffer(commandBuffer, upload.bytes, 0, 0);
        } else {
            upload.buffer->uploadToBuffer(commandBuffer);
        }
    }

    // World geometry feeds acceleration structure builds and ray tracing, and the stages that read it as plain data.
    // Section buffers also hold the inputs of their opacity micromaps, where the device has them.
    const VkPipelineStageFlags2 worldReaders =
        VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT | VK_PIPELINE_STAGE_2_VERTEX_ATTRIBUTE_INPUT_BIT |
        VK_PIPELINE_STAGE_2_INDEX_INPUT_BIT | VK_PIPELINE_STAGE_2_ACCELERATION_STRUCTURE_BUILD_BIT_KHR |
        gpu::Device::tracingStages() |
        (gpu::opacityMicromapsEnabled() ? VK_PIPELINE_STAGE_2_MICROMAP_BUILD_BIT_EXT : VK_PIPELINE_STAGE_2_NONE);
    constexpr VkAccessFlags2 readWrite = VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT;
    uploadBarriers_.clear();
    for (const auto &upload : importantUploads_) {
        uploadBarriers_.push_back(bufferBarrier(upload.buffer->vkBuffer(), queueFamily, VK_PIPELINE_STAGE_2_TRANSFER_BIT,
                                                readWrite, worldReaders, readWrite));
    }
    recordBarriers(commandBuffer->vkCommandBuffer(), uploadBarriers_);
    importantUploads_.clear();
}

void Buffers::queueImportantWorldUpload(std::shared_ptr<gpu::DeviceLocalBuffer> buffer, size_t bytes) {
    if (buffer == nullptr) return;
    std::scoped_lock lock(mutex_);
    importantUploads_.push_back({std::move(buffer), bytes});
}

void Buffers::setCurrentFrameEntityLights(VkDeviceAddress address, uint32_t count) {
    auto framework = this->framework();
    const uint32_t frame = framework->safeAcquireCurrentContext()->frameIndex;
    std::scoped_lock lock(mutex_);
    const uint32_t validCount = (address != 0 && count > 0) ? count : 0u;
    const uint32_t lo = validCount > 0 ? low32(address) : 0u;
    const uint32_t hi = validCount > 0 ? high32(address) : 0u;
    lastWorld_.entityLightCount = validCount;
    lastWorld_.entityLightAddressLo = lo;
    lastWorld_.entityLightAddressHi = hi;
    lastWorld_.entityLightPad = 0;
    if (frame < uniforms_.size() && uniforms_[frame].world != nullptr) {
        const uint32_t words[4] = {validCount, lo, hi, 0u};
        write(*uniforms_[frame].world, words, sizeof(words), offsetof(gpu::Data::WorldUBO, entityLightCount));
    }
}

void Buffers::setAndUploadWorldUniformBuffer(gpu::Data::WorldUBO &ubo) {
    auto framework = this->framework();
    const uint32_t frame = framework->safeAcquireCurrentContext()->frameIndex;

    // Minecraft's projection is OpenGL's: y points up and depth runs from -1 to 1. Vulkan's y points down and its
    // depth runs from 0 to 1.
    glm::mat4 glToVulkan(1.0f);
    glToVulkan[1][1] = -1.0f;
    glToVulkan[2][2] = 0.5f;
    glToVulkan[3][2] = 0.5f;
    ubo.cameraProjMat = glToVulkan * ubo.cameraProjMat;
    ubo.cameraViewMatInv = glm::inverse(ubo.cameraViewMat);
    ubo.cameraEffectedViewMatInv = glm::inverse(ubo.cameraEffectedViewMat);
    ubo.cameraProjMatInv = glm::inverse(ubo.cameraProjMat);

    // What the world, the chunks and the entities publish is read before taking the lock: they take theirs, then
    // call in here.
    ubo.handPrimaryBounds = hand_primary::fullScreen();
    ubo.entityLightCount = 0;
    ubo.entityLightAddressLo = 0;
    ubo.entityLightAddressHi = 0;
    ubo.entityLightPad = 0;
    ubo.lodCoverageAddressLo = 0;
    ubo.lodCoverageAddressHi = 0;
    ubo.lodCoveragePad0 = 0;
    ubo.lodCoveragePad1 = 0;
    ubo.cameraPos = glm::dvec4(0.0);
    ubo.cameraPosFloat = glm::vec4(0.0f);
    ubo.chunkGridInfo = glm::ivec4(0);
    ubo.chunkStorageSectionPos = glm::ivec4(0);
    if (auto world = Renderer::instance().world(); world != nullptr) {
        ubo.cameraPos = glm::dvec4(world->getCameraPos(), 0.0);
        ubo.cameraPosFloat = glm::vec4(ubo.cameraPos);
        if (auto chunks = world->chunks(); chunks != nullptr) {
            const VkDeviceAddress coverage = chunks->lodCoverageAddress();
            ubo.lodCoverageAddressLo = low32(coverage);
            ubo.lodCoverageAddressHi = high32(coverage);
            ubo.chunkGridInfo = chunks->chunkGridInfo();
            ubo.chunkStorageSectionPos = chunks->chunkStorageSectionPos();
        }
        if (auto entities = world->entities(); entities != nullptr) {
            const VkDeviceAddress lights = entities->lightBufferAddress();
            const uint32_t lightCount = entities->lightCount();
            if (lights != 0 && lightCount > 0) {
                ubo.entityLightCount = lightCount;
                ubo.entityLightAddressLo = low32(lights);
                ubo.entityLightAddressHi = high32(lights);
            }
        }
    }

    std::scoped_lock lock(mutex_);
    ubo.seed = static_cast<uint32_t>(seedDistribution_(seedEngine_));
    ubo.frameCounter = frameCounter_++;
    std::copy(packParams_.begin(), packParams_.end(), ubo.packParams);
    const auto changes = Chunks::lightChanges(glm::dvec3(ubo.cameraPos), framesSinceTimeSet_);
    std::copy(changes.begin(), changes.end(), ubo.lightChanges);
    ubo.cameraLens = cameraLens_;
    if (photoJitter_) {
        ubo.cameraJitter = r2Jitter(jitterIndex_++) - glm::vec2(0.5f);
    } else {
        ubo.cameraJitter =
            useJitter_ ? halton(static_cast<uint32_t>(jitterIndex_++ % kJitterPhases) + 1u) - glm::vec2(0.5f) : glm::vec2(0.0f);
    }

    FrameUniforms &uniforms = uniforms_[frame];
    uniforms.heldLightHistoryReset = held_light_history::changed(ubo, lastWorld_);
    constexpr VkBufferUsageFlags usage = VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT;
    write(*ensureUniform(uniforms.world, *framework, sizeof(ubo), usage), &ubo, sizeof(ubo));
    write(*ensureUniform(uniforms.lastWorld, *framework, sizeof(ubo), usage), &lastWorld_, sizeof(lastWorld_));
    lastWorld_ = ubo;
}

void Buffers::setTracedSize(const glm::vec4 &size) {
    auto framework = this->framework();
    const uint32_t frame = framework->safeAcquireCurrentContext()->frameIndex;
    std::scoped_lock lock(mutex_);
    lastWorld_.tracedSize = size;
    if (frame < uniforms_.size() && uniforms_[frame].world != nullptr) {
        write(*uniforms_[frame].world, &size, sizeof(size), offsetof(gpu::Data::WorldUBO, tracedSize));
    }
}

gpu::Data::WorldUBO Buffers::lastWrittenWorldUniform() {
    std::scoped_lock lock(mutex_);
    return lastWorld_;
}

void Buffers::setPackParams(const std::array<glm::vec4, PRISM_PACK_PARAM_COUNT> &params) {
    std::scoped_lock lock(mutex_);
    packParams_ = params;
    // A rebuild runs inside a frame whose world uniform was already written, with the previous pack's values (all
    // zero at startup: no bounces, no sun). Every slot's uniform gets the new ones; the queue is idle during a rebuild.
    for (auto &uniforms : uniforms_) {
        if (uniforms.world != nullptr) {
            write(*uniforms.world, packParams_.data(), sizeof(packParams_), offsetof(gpu::Data::WorldUBO, packParams));
        }
    }
}

void Buffers::setPackParam(uint32_t slot, const glm::vec4 &value) {
    std::scoped_lock lock(mutex_);
    if (slot < packParams_.size()) packParams_[slot] = value;
}

void Buffers::setUseJitter(bool useJitter) {
    std::scoped_lock lock(mutex_);
    useJitter_ = useJitter;
}

void Buffers::setCameraLens(const glm::vec4 &lens) {
    std::scoped_lock lock(mutex_);
    cameraLens_ = lens;
}

void Buffers::setPhotoJitter(bool active) {
    std::scoped_lock lock(mutex_);
    if (photoJitter_ != active) {
        photoJitter_ = active;
        jitterIndex_ = 0;
    }
}

void Buffers::setAndUploadSkyUniformBuffer(const gpu::Data::SkyUBO &source) {
    auto framework = this->framework();
    const uint32_t frame = framework->safeAcquireCurrentContext()->frameIndex;
    std::scoped_lock lock(mutex_);
    gpu::Data::SkyUBO ubo = source;
    // When the time is set, light kept over time (the fog's grids) belongs to another hour.
    ubo.biomeFogHeights.w =
        time_set::changed(ubo, lastSunDirection_, lastSky_.skyType) || time_set::packSkyChanged(ubo, lastSky_) ? 1.0f : 0.0f;
    // Not on the first frame of all, when there is no hour before.
    const bool known = glm::dot(lastSunDirection_, lastSunDirection_) > 0.0f;
    if (ubo.biomeFogHeights.w > 0.5f && known) {
        framesSinceTimeSet_ = 0;
    } else if (framesSinceTimeSet_ < (1u << 20)) {
        framesSinceTimeSet_++;
    }
    lastSunDirection_ = ubo.sunDirection;
    lastSky_ = ubo;
    auto &buffer = ensureUniform(uniforms_[frame].sky, *framework, sizeof(ubo), VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT);
    write(*buffer, &ubo, sizeof(ubo));
}

gpu::Data::SkyUBO Buffers::lastWrittenSkyUniform() {
    std::scoped_lock lock(mutex_);
    return lastSky_;
}

void Buffers::setAndUploadTextureMappingBuffer(const gpu::Data::TextureMapping &mapping) {
    auto framework = this->framework();
    const uint32_t frame = framework->safeAcquireCurrentContext()->frameIndex;
    std::scoped_lock lock(mutex_);
    auto &buffer =
        ensureUniform(uniforms_[frame].textureMapping, *framework, sizeof(mapping), VK_BUFFER_USAGE_STORAGE_BUFFER_BIT);
    write(*buffer, &mapping, sizeof(mapping));
}

std::shared_ptr<gpu::HostVisibleBuffer>
Buffers::uniform(std::shared_ptr<gpu::HostVisibleBuffer> FrameUniforms::*member) {
    const uint32_t frame = currentFrame();
    std::scoped_lock lock(mutex_);
    return uniforms_[frame].*member;
}

std::shared_ptr<gpu::HostVisibleBuffer> Buffers::worldUniformBuffer() {
    return uniform(&FrameUniforms::world);
}

std::shared_ptr<gpu::HostVisibleBuffer> Buffers::lastWorldUniformBuffer() {
    return uniform(&FrameUniforms::lastWorld);
}

bool Buffers::heldLightHistoryReset() {
    const uint32_t frame = currentFrame();
    std::scoped_lock lock(mutex_);
    // The time being set is a changed source too: the sun's light of the hour before is not this frame's.
    return uniforms_[frame].heldLightHistoryReset || framesSinceTimeSet_ == 0;
}

std::shared_ptr<gpu::HostVisibleBuffer> Buffers::skyUniformBuffer() {
    return uniform(&FrameUniforms::sky);
}

std::shared_ptr<gpu::HostVisibleBuffer> Buffers::textureMappingBuffer() {
    return uniform(&FrameUniforms::textureMapping);
}

std::shared_ptr<gpu::DeviceLocalBuffer> Buffers::lightMeterBuffer() {
    std::scoped_lock lock(mutex_);
    if (lightMeter_ == nullptr) {
        auto framework = this->framework();
        lightMeter_ = gpu::DeviceLocalBuffer::create(framework->vma(), framework->device(), LIGHT_METER_BYTES,
                                                     VK_BUFFER_USAGE_STORAGE_BUFFER_BIT |
                                                         VK_BUFFER_USAGE_TRANSFER_SRC_BIT |
                                                         VK_BUFFER_USAGE_TRANSFER_DST_BIT);
    }
    return lightMeter_;
}
