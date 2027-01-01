#include "prism/gpu/pipeline.hpp"

#include "prism/gpu/descriptor.hpp"
#include "prism/gpu/device.hpp"
#include "prism/gpu/diagnostics.hpp"
#include "prism/gpu/render_pass.hpp"
#include "prism/gpu/retire.hpp"
#include "prism/gpu/shader.hpp"
#include "prism/util/logging.hpp"

#include <stdexcept>
#include <string>
#include <utility>
#include <vector>

namespace gpu {
namespace {

[[noreturn]] void throwBuildFailure(const std::string &what, VkResult result) {
    throw std::runtime_error(what + " could not be built (" + std::to_string(result) + ")");
}

} // namespace

VkPipelineShaderStageCreateInfo shaderStageInfo(VkShaderModule shaderModule, VkShaderStageFlagBits shaderStage) {
    VkPipelineShaderStageCreateInfo info{VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO};
    info.stage = shaderStage;
    info.module = shaderModule;
    info.pName = "main";
    return info;
}

// ---- PipelineObject

PipelineObject::PipelineObject(std::shared_ptr<Device> device, VkPipeline pipeline)
    : device_(std::move(device)), pipeline_(pipeline) {}

PipelineObject::~PipelineObject() {
    if (pipeline_ == VK_NULL_HANDLE) return;
    retire::later([device = std::move(device_), pipeline = pipeline_] {
        vkDestroyPipeline(device->vkDevice(), pipeline, nullptr);
    });
}

VkPipeline &PipelineObject::vkPipeline() {
    return pipeline_;
}

// ---- GraphicsPipelineBuilder

GraphicsPipelineBuilder::ShaderStageBuilder::ShaderStageBuilder(GraphicsPipelineBuilder &parent) : parent_(parent) {}

GraphicsPipelineBuilder::ShaderStageBuilder &
GraphicsPipelineBuilder::ShaderStageBuilder::defineShaderStage(VkPipelineShaderStageCreateInfo shaderStageCreateInfo) {
    parent_.shaderStages_.push_back(shaderStageCreateInfo);
    return *this;
}

GraphicsPipelineBuilder::ShaderStageBuilder &
GraphicsPipelineBuilder::ShaderStageBuilder::defineShaderStage(VkShaderModule shaderModule,
                                                               VkShaderStageFlagBits shaderStage) {
    parent_.shaderStages_.push_back(shaderStageInfo(shaderModule, shaderStage));
    return *this;
}

GraphicsPipelineBuilder::ShaderStageBuilder &
GraphicsPipelineBuilder::ShaderStageBuilder::defineShaderStage(std::shared_ptr<Shader> shader,
                                                               VkShaderStageFlagBits shaderStage) {
    parent_.shaderStages_.push_back(shaderStageInfo(shader->vkShaderModule(), shaderStage));
    parent_.referenced_.push_back(std::move(shader));
    return *this;
}

GraphicsPipelineBuilder &GraphicsPipelineBuilder::ShaderStageBuilder::endShaderStage() {
    return parent_;
}

GraphicsPipelineBuilder::ColorBlendAttachmentStateBuilder::ColorBlendAttachmentStateBuilder(
    GraphicsPipelineBuilder &parent)
    : parent_(parent) {}

GraphicsPipelineBuilder::ColorBlendAttachmentStateBuilder &
GraphicsPipelineBuilder::ColorBlendAttachmentStateBuilder::defineColorBlendAttachmentState(
    VkPipelineColorBlendAttachmentState colorBlendAttachmentState) {
    parent_.colorBlendAttachments_.push_back(colorBlendAttachmentState);
    return *this;
}

GraphicsPipelineBuilder::ColorBlendAttachmentStateBuilder &
GraphicsPipelineBuilder::ColorBlendAttachmentStateBuilder::defineDefaultColorBlendAttachmentState() {
    return defineColorBlendAttachmentState({
        .blendEnable = VK_FALSE,
        .srcColorBlendFactor = VK_BLEND_FACTOR_ONE,
        .dstColorBlendFactor = VK_BLEND_FACTOR_ZERO,
        .colorBlendOp = VK_BLEND_OP_ADD,
        .srcAlphaBlendFactor = VK_BLEND_FACTOR_ONE,
        .dstAlphaBlendFactor = VK_BLEND_FACTOR_ZERO,
        .alphaBlendOp = VK_BLEND_OP_ADD,
        .colorWriteMask =
            VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT | VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT,
    });
}

GraphicsPipelineBuilder &GraphicsPipelineBuilder::ColorBlendAttachmentStateBuilder::endColorBlendAttachmentState() {
    parent_.colorBlendState_.attachmentCount = static_cast<uint32_t>(parent_.colorBlendAttachments_.size());
    parent_.blendsDefinedAttachments_ = true;
    return parent_;
}

GraphicsPipelineBuilder &GraphicsPipelineBuilder::defineRenderPass(std::shared_ptr<RenderPass> renderPass,
                                                                   uint32_t subpassIndex) {
    renderPass_ = renderPass->vkRenderPass();
    subpassIndex_ = subpassIndex;
    referenced_.push_back(std::move(renderPass));
    return *this;
}

GraphicsPipelineBuilder::ShaderStageBuilder &GraphicsPipelineBuilder::beginShaderStage() {
    return shaderStageBuilder_;
}

GraphicsPipelineBuilder &
GraphicsPipelineBuilder::defineVertexInputState(VkPipelineVertexInputStateCreateInfo vertexInputStateCreateInfo) {
    vertexInputState_ = vertexInputStateCreateInfo;
    return *this;
}

template <>
GraphicsPipelineBuilder &GraphicsPipelineBuilder::defineVertexInputState<void>() {
    vertexInputState_ = {VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO};
    return *this;
}

GraphicsPipelineBuilder &GraphicsPipelineBuilder::useVertexLayout(const VertexLayoutInfo &layout) {
    vertexInputState_ = {VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO};
    vertexInputState_.vertexBindingDescriptionCount = 1;
    vertexInputState_.pVertexBindingDescriptions = &layout.bindingDescription;
    vertexInputState_.vertexAttributeDescriptionCount = static_cast<uint32_t>(layout.attributeDescriptions.size());
    vertexInputState_.pVertexAttributeDescriptions = layout.attributeDescriptions.data();
    return *this;
}

GraphicsPipelineBuilder &GraphicsPipelineBuilder::defineViewportScissorState(ViewPortAndScissor viewPortAndScissor) {
    viewPortAndScissor_ = viewPortAndScissor;
    viewportState_ = {
        .sType = VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO,
        .viewportCount = 1,
        .pViewports = &viewPortAndScissor_.viewport,
        .scissorCount = 1,
        .pScissors = &viewPortAndScissor_.scissor,
    };
    return *this;
}

GraphicsPipelineBuilder &
GraphicsPipelineBuilder::defineRasterizationState(VkPipelineRasterizationStateCreateInfo rasterizationStateCreateInfo) {
    rasterizationState_ = rasterizationStateCreateInfo;
    return *this;
}

GraphicsPipelineBuilder::ColorBlendAttachmentStateBuilder &GraphicsPipelineBuilder::beginColorBlendAttachmentState() {
    return colorBlendAttachmentStateBuilder_;
}

GraphicsPipelineBuilder &
GraphicsPipelineBuilder::definePipelineLayout(std::shared_ptr<DescriptorTable> descriptorTable) {
    pipelineLayout_ = descriptorTable->vkPipelineLayout();
    referenced_.push_back(std::move(descriptorTable));
    return *this;
}

GraphicsPipelineBuilder &GraphicsPipelineBuilder::definePipelineLayout(VkPipelineLayout pipelineLayout) {
    pipelineLayout_ = pipelineLayout;
    return *this;
}

GraphicsPipelineBuilder &GraphicsPipelineBuilder::defineDepthStencilState(DepthStencilState depthStencilState) {
    depthStencilState_ = {
        .sType = VK_STRUCTURE_TYPE_PIPELINE_DEPTH_STENCIL_STATE_CREATE_INFO,
        .flags = depthStencilState.flags,
        .depthTestEnable = depthStencilState.depthTestEnable,
        .depthWriteEnable = depthStencilState.depthWriteEnable,
        .depthCompareOp = depthStencilState.depthCompareOp,
        .depthBoundsTestEnable = depthStencilState.depthBoundsTestEnable,
        .stencilTestEnable = depthStencilState.stencilTestEnable,
        .front = depthStencilState.front,
        .back = depthStencilState.back,
        .minDepthBounds = depthStencilState.minDepthBounds,
        .maxDepthBounds = depthStencilState.maxDepthBounds,
    };
    return *this;
}

std::shared_ptr<GraphicsPipeline> GraphicsPipelineBuilder::build(std::shared_ptr<Device> device) const {
    VkPipelineColorBlendStateCreateInfo colorBlendState = colorBlendState_;
    if (blendsDefinedAttachments_) colorBlendState.pAttachments = colorBlendAttachments_.data();

    VkGraphicsPipelineCreateInfo info{VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO};
    info.stageCount = static_cast<uint32_t>(shaderStages_.size());
    info.pStages = shaderStages_.data();
    info.pVertexInputState = &vertexInputState_;
    info.pInputAssemblyState = &inputAssemblyState_;
    info.pViewportState = &viewportState_;
    info.pRasterizationState = &rasterizationState_;
    info.pMultisampleState = &multisampleState_;
    info.pDepthStencilState = &depthStencilState_;
    info.pColorBlendState = &colorBlendState;
    info.layout = pipelineLayout_;
    info.renderPass = renderPass_;
    info.subpass = subpassIndex_;
    info.basePipelineHandle = VK_NULL_HANDLE;
    info.basePipelineIndex = -1;

    VkPipeline pipeline = VK_NULL_HANDLE;
    const diagnostics::BuildNote note("a graphics pipeline");
    const VkResult result =
        vkCreateGraphicsPipelines(device->vkDevice(), device->pipelineCache(), 1, &info, nullptr, &pipeline);
    if (result != VK_SUCCESS) throwBuildFailure("graphics pipeline", result);
    return GraphicsPipeline::create(std::move(device), pipeline);
}

// ---- ComputePipelineBuilder

ComputePipelineBuilder &ComputePipelineBuilder::defineShader(std::shared_ptr<Shader> shader) {
    shaderModule_ = shader->vkShaderModule();
    shader_ = std::move(shader);
    return *this;
}

ComputePipelineBuilder &ComputePipelineBuilder::definePipelineLayout(std::shared_ptr<DescriptorTable> descriptorTable) {
    pipelineLayout_ = descriptorTable->vkPipelineLayout();
    descriptorTable_ = std::move(descriptorTable);
    return *this;
}

std::shared_ptr<ComputePipeline> ComputePipelineBuilder::build(std::shared_ptr<Device> device) const {
    VkComputePipelineCreateInfo info{VK_STRUCTURE_TYPE_COMPUTE_PIPELINE_CREATE_INFO};
    if (diagnostics::pipelineStatsEnabled()) info.flags |= VK_PIPELINE_CREATE_CAPTURE_STATISTICS_BIT_KHR;
    info.stage = shaderStageInfo(shaderModule_, VK_SHADER_STAGE_COMPUTE_BIT);
    info.layout = pipelineLayout_;

    VkPipeline pipeline = VK_NULL_HANDLE;
    const diagnostics::BuildNote note(shader_->label());
    VkResult result =
        shader_->playedRefusal()
            ? VK_ERROR_UNKNOWN
            : vkCreateComputePipelines(device->vkDevice(), device->pipelineCache(), 1, &info, nullptr, &pipeline);
    // A driver that has no OpConvertUToPtr fails the pipeline and says so only to its own log. The same shader is tried
    // with its pointers made in the other ways, and what the driver takes is what the shaders after it are given.
    for (const PointerForm form : {PointerForm::Halves, PointerForm::Whole}) {
        if (result == VK_SUCCESS) break;
        const std::shared_ptr<Shader> changed = shader_->withPointers(form);
        if (changed == nullptr) break;
        info.stage = shaderStageInfo(changed->vkShaderModule(), VK_SHADER_STAGE_COMPUTE_BIT);
        const VkResult again =
            vkCreateComputePipelines(device->vkDevice(), device->pipelineCache(), 1, &info, nullptr, &pipeline);
        radiante::out() << "[Build] " + shader_->label() + " failed (" + std::to_string(result) +
                               "); with its pointers in form " + std::to_string(static_cast<int>(form)) +
                               (again == VK_SUCCESS ? " it compiles" : " as well (" + std::to_string(again) + ")")
                        << std::endl;
        if (again == VK_SUCCESS) Shader::setPointerForm(form);
        result = again;
    }
    // The same shader as it was written: a phone's driver may fail on what the optimizer made of it, without a reason. Not a long
    // one: as written it is twice as long, and the Adreno 830's driver ends the game over those of 96 KB and more.
    constexpr size_t kLongestUnoptimized = 64 * 1024;
    if (result != VK_SUCCESS && shader_->bytes() <= kLongestUnoptimized) {
        if (const std::shared_ptr<Shader> plain = shader_->unoptimized()) {
            info.stage = shaderStageInfo(plain->vkShaderModule(), VK_SHADER_STAGE_COMPUTE_BIT);
            const VkResult again =
                vkCreateComputePipelines(device->vkDevice(), device->pipelineCache(), 1, &info, nullptr, &pipeline);
            radiante::out() << "[Build] " + shader_->label() + " failed (" + std::to_string(result) + "); unoptimized" +
                                   (again == VK_SUCCESS ? " it compiles" : " as well (" + std::to_string(again) + ")")
                            << std::endl;
            result = again;
        }
    }
    if (result != VK_SUCCESS) throwBuildFailure("compute pipeline " + shader_->label(), result);
    if (diagnostics::pipelineStatsEnabled()) diagnostics::logPipelineStats(device->vkDevice(), pipeline, shader_->label());
    return ComputePipeline::create(std::move(device), pipeline);
}

} // namespace gpu
