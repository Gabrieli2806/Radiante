#include "prism/render/modules/world/fsr_upscaler/snapdragon_gsr.hpp"

#include "prism/render/gpu_profiler.hpp"
#include "prism/render/render_framework.hpp"
#include "prism/render/renderer.hpp"

#include <cmath>
#include <initializer_list>

namespace prism {
namespace {

// The push constants of the three passes (shaders/world/upscaler/sgsr2_*.comp).
struct Constants {
    uint32_t renderSize[2];
    uint32_t displaySize[2];
    float renderSizeRcp[2];
    float displaySizeRcp[2];
    float jitterOffset[2];
    float cameraFovAngleHor;
    float minLerpContribution;
    uint32_t sameCamera;
    uint32_t reset;
};

// How much of a history colour outside its surroundings' range is kept while nothing moves, as Qualcomm's sample sets it.
constexpr float kMinLerpContribution = 0.3f;

// Sampled images from binding 0, then storage images, then the one buffer.
std::shared_ptr<gpu::DescriptorTable>
makeTable(const std::shared_ptr<gpu::Device> &device, uint32_t sampled, uint32_t storage) {
    gpu::DescriptorTableBuilder builder;
    auto &bindings = builder.beginDescriptorLayoutSet().beginDescriptorLayoutSetBinding();
    for (uint32_t binding = 0; binding <= sampled + storage; binding++) {
        bindings.defineDescriptorLayoutSetBinding({
            .binding = binding,
            .descriptorType = binding < sampled           ? VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER :
                              binding < sampled + storage ? VK_DESCRIPTOR_TYPE_STORAGE_IMAGE :
                                                            VK_DESCRIPTOR_TYPE_STORAGE_BUFFER,
            .descriptorCount = 1,
            .stageFlags = VK_SHADER_STAGE_COMPUTE_BIT,
        });
    }
    bindings.endDescriptorLayoutSetBinding().endDescriptorLayoutSet().definePushConstant({
        .stageFlags = VK_SHADER_STAGE_COMPUTE_BIT,
        .offset = 0,
        .size = sizeof(Constants),
    });
    return builder.build(device);
}

std::shared_ptr<gpu::ComputePipeline> makePipeline(const std::shared_ptr<gpu::Device> &device,
                                                   const std::shared_ptr<gpu::DescriptorTable> &layout,
                                                   const char *spirvPath) {
    auto shader = gpu::Shader::create(device, (Renderer::folderPath / spirvPath).string());
    return gpu::ComputePipelineBuilder{}.defineShader(shader).definePipelineLayout(layout).build(device);
}

void run(gpu::CommandBuffer &commandBuffer,
         const std::shared_ptr<gpu::DescriptorTable> &table,
         const std::shared_ptr<gpu::ComputePipeline> &pipeline,
         const Constants &constants,
         VkExtent2D size) {
    commandBuffer.bindDescriptorTable(table, VK_PIPELINE_BIND_POINT_COMPUTE);
    commandBuffer.bindComputePipeline(pipeline);
    vkCmdPushConstants(commandBuffer.vkCommandBuffer(), table->vkPipelineLayout(), VK_SHADER_STAGE_COMPUTE_BIT, 0,
                       sizeof(Constants), &constants);
    vkCmdDispatch(commandBuffer.vkCommandBuffer(), (size.width + 7) / 8, (size.height + 7) / 8, 1);
}

} // namespace

SnapdragonGsr::SnapdragonGsr(Framework &framework,
                             uint32_t renderWidth,
                             uint32_t renderHeight,
                             uint32_t displayWidth,
                             uint32_t displayHeight,
                             uint32_t frameCount)
    : renderSize_{renderWidth, renderHeight}, displaySize_{displayWidth, displayHeight} {
    auto device = framework.device();
    linear_ = gpu::Sampler::create(device, VK_FILTER_LINEAR, VK_SAMPLER_MIPMAP_MODE_NEAREST,
                                   VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE);
    nearest_ = gpu::Sampler::create(device, VK_FILTER_NEAREST, VK_SAMPLER_MIPMAP_MODE_NEAREST,
                                    VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE);
    const auto image = [&](VkExtent2D size, VkFormat format) {
        return gpu::DeviceLocalImage::create(device, framework.vma(), false, size.width, size.height, 1, format,
                                             VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_SAMPLED_BIT);
    };
    motionDepthClip_ = image(renderSize_, VK_FORMAT_R16G16B16A16_SFLOAT);
    packedColor_ = image(renderSize_, VK_FORMAT_R32_UINT);
    for (auto &history : history_) history = image(displaySize_, VK_FORMAT_R16G16B16A16_SFLOAT);
    for (auto &depths : near_) depths = image(renderSize_, VK_FORMAT_R16_SFLOAT);

    level_ = gpu::DeviceLocalBuffer::create(framework.vma(), device, false, 2 * sizeof(float),
                                            VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, 0, VMA_MEMORY_USAGE_GPU_ONLY);

    for (uint32_t i = 0; i < frameCount; i++) {
        meterTables_.push_back(makeTable(device, 1, 0));
        convertTables_.push_back(makeTable(device, 4, 3));
        upscaleTables_.push_back(makeTable(device, 3, 2));
        meterTables_.back()->bindBuffer(level_, 0, 1);
        convertTables_.back()->bindBuffer(level_, 0, 7);
        upscaleTables_.back()->bindBuffer(level_, 0, 5);
    }
    meter_ = makePipeline(device, meterTables_.front(), "shaders/world/upscaler/sgsr2_meter_comp.spv");
    convert_ = makePipeline(device, convertTables_.front(), "shaders/world/upscaler/sgsr2_convert_comp.spv");
    upscale_ = makePipeline(device, upscaleTables_.front(), "shaders/world/upscaler/sgsr2_upscale_comp.spv");
}

void SnapdragonGsr::record(gpu::CommandBuffer &commandBuffer, uint32_t frameIndex, const Frame &frame) {
    const auto &past = history_[turn_];
    const auto &next = history_[turn_ ^ 1u];
    const auto &pastNear = near_[turn_];
    const auto &nextNear = near_[turn_ ^ 1u];
    turn_ ^= 1u;

    // Whether this frame is seen from where the last one was. The jitter is not in the matrix.
    float change = static_cast<float>(glm::length(frame.cameraPosition - lastCameraPosition_));
    for (int column = 0; column < 4; column++) {
        for (int row = 0; row < 4; row++) {
            change += std::abs(frame.viewProjection[column][row] - lastViewProjection_[column][row]);
        }
    }
    const bool still = change < 1e-5f;
    lastViewProjection_ = frame.viewProjection;
    lastCameraPosition_ = frame.cameraPosition;

    const Constants constants{
        .renderSize = {renderSize_.width, renderSize_.height},
        .displaySize = {displaySize_.width, displaySize_.height},
        .renderSizeRcp = {1.0f / static_cast<float>(renderSize_.width), 1.0f / static_cast<float>(renderSize_.height)},
        .displaySizeRcp = {1.0f / static_cast<float>(displaySize_.width),
                           1.0f / static_cast<float>(displaySize_.height)},
        .jitterOffset = {frame.jitter.x, frame.jitter.y},
        .cameraFovAngleHor = frame.tanHalfFovHorizontal,
        .minLerpContribution = still ? kMinLerpContribution : 0.0f,
        .sameCamera = still ? 1u : 0u,
        .reset = frame.reset || !historyKept_ ? 1u : 0u,
    };

    constexpr VkImageLayout kSampled = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
    // One group: it averages a fixed number of points, whatever the size.
    constexpr VkAccessFlags2 kReadWrite = VK_ACCESS_2_SHADER_STORAGE_READ_BIT | VK_ACCESS_2_SHADER_STORAGE_WRITE_BIT;
    const auto &meterTable = meterTables_.at(frameIndex);
    meterTable->bindSamplerImage(nearest_, frame.color, kSampled, 0, 0, 0);
    commandBuffer.sync({{frame.color, gpu::ImageUsage::Sampled}});
    commandBuffer.memoryBarrier(VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT, kReadWrite,
                                VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT, kReadWrite);
    run(commandBuffer, meterTable, meter_, constants, {8, 8});
    commandBuffer.memoryBarrier(VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT, kReadWrite,
                                VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT, kReadWrite);

    const auto &convertTable = convertTables_.at(frameIndex);
    convertTable->bindSamplerImage(nearest_, frame.color, kSampled, 0, 0, 0);
    convertTable->bindSamplerImage(nearest_, frame.depth, kSampled, 0, 1, 0);
    convertTable->bindSamplerImage(nearest_, frame.motionVectors, kSampled, 0, 2, 0);
    convertTable->bindSamplerImage(nearest_, pastNear, kSampled, 0, 3, 0);
    convertTable->bindImage(motionDepthClip_, VK_IMAGE_LAYOUT_GENERAL, 0, 4);
    convertTable->bindImage(packedColor_, VK_IMAGE_LAYOUT_GENERAL, 0, 5);
    convertTable->bindImage(nextNear, VK_IMAGE_LAYOUT_GENERAL, 0, 6);
    commandBuffer.sync({
        {frame.color, gpu::ImageUsage::Sampled},
        {frame.depth, gpu::ImageUsage::Sampled},
        {frame.motionVectors, gpu::ImageUsage::Sampled},
        {pastNear, gpu::ImageUsage::Sampled},
        {motionDepthClip_, gpu::ImageUsage::StorageWrite, 0, true},
        {packedColor_, gpu::ImageUsage::StorageWrite, 0, true},
        {nextNear, gpu::ImageUsage::StorageWrite, 0, true},
    });
    run(commandBuffer, convertTable, convert_, constants, renderSize_);
    GpuProfiler::detail(commandBuffer.vkCommandBuffer(), "gsr_convert");

    const auto &upscaleTable = upscaleTables_.at(frameIndex);
    upscaleTable->bindSamplerImage(linear_, past, kSampled, 0, 0, 0);
    upscaleTable->bindSamplerImage(linear_, motionDepthClip_, kSampled, 0, 1, 0);
    upscaleTable->bindSamplerImage(nearest_, packedColor_, kSampled, 0, 2, 0);
    upscaleTable->bindImage(frame.output, VK_IMAGE_LAYOUT_GENERAL, 0, 3);
    upscaleTable->bindImage(next, VK_IMAGE_LAYOUT_GENERAL, 0, 4);
    commandBuffer.sync({
        {past, gpu::ImageUsage::Sampled},
        {motionDepthClip_, gpu::ImageUsage::Sampled},
        {packedColor_, gpu::ImageUsage::Sampled},
        {frame.output, gpu::ImageUsage::StorageWrite, 0, true},
        {next, gpu::ImageUsage::StorageWrite, 0, true},
    });
    run(commandBuffer, upscaleTable, upscale_, constants, displaySize_);
    GpuProfiler::detail(commandBuffer.vkCommandBuffer(), "gsr_upscale");
    historyKept_ = true;
}

} // namespace prism
