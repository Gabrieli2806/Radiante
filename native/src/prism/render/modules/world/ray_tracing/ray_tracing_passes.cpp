#include "prism/render/modules/world/ray_tracing/ray_tracing_internal.hpp"

// ---- RayTracingModule: passes

void RayTracingModule::addPass(const ShaderPackLoader::PassConfig &config,
                               const std::shared_ptr<gpu::DeviceLocalBuffer> &executionBuffer) {
    Pass entry;
    switch (config.type) {
        case ShaderPackLoader::PassConfig::Type::FullScreen: {
            const auto &fullScreen = config.fullScreen;
            entry.name = fullScreen.name;
            entry.target = {
                .name = fullScreen.target,
                .target = targetIndex(fullScreen.target),
                .layout = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,
            };
            const auto target = findImage(entry.target, 0);
            if (target == nullptr) throw std::runtime_error("Invalid full-screen pass target: " + fullScreen.target);
            if (fullScreen.face.has_value() && target->layer() != 6) {
                throw std::runtime_error("Full-screen pass face requires cube target: " + fullScreen.name);
            }
            if (fullScreen.face.has_value() && *fullScreen.face >= target->layer()) {
                throw std::runtime_error("Full-screen pass face out of range: " + fullScreen.name);
            }
            if (fullScreen.layer.has_value() && target->layer() <= 1) {
                throw std::runtime_error("Full-screen pass layer requires array target: " + fullScreen.name);
            }
            if (fullScreen.layer.has_value() && *fullScreen.layer >= target->layer()) {
                throw std::runtime_error("Full-screen pass layer out of range: " + fullScreen.name);
            }
            entry.targetExtent = {target->width(), target->height()};
            entry.targetLayers = target->layer();

            auto pass = std::make_shared<FullScreenPass>();
            pass->config = fullScreen;
            pass->executionBuffer = executionBuffer;
            makeRenderTargets(entry, *pass);
            entry.pass = std::move(pass);
            break;
        }
        case ShaderPackLoader::PassConfig::Type::Render:
            throw std::runtime_error("render pass is only supported by post_render stage: " + config.render.name);
        case ShaderPackLoader::PassConfig::Type::Compute: {
            auto pass = std::make_shared<ComputePass>();
            pass->config = config.compute;
            pass->executionBuffer = executionBuffer;
            entry.name = pass->config.name;
            entry.pass = std::move(pass);
            break;
        }
    }
    entry.profilerMark = "rt:" + entry.name;
    // The execution script calls passes by name; of two with the same name, the first is the one it gets.
    passIndices_.emplace(entry.name, passes_.size());
    passes_.push_back(std::move(entry));
}

void RayTracingModule::makeRenderTargets(Pass &entry, FullScreenPass &pass) {
    auto device = framework_.lock()->device();
    pass.renderPass = gpu::RenderPassBuilder{}
                          .beginAttachmentDescription()
                          .defineAttachmentDescription({
                              .format = findImage(entry.target, 0)->vkFormat(),
                              .samples = VK_SAMPLE_COUNT_1_BIT,
                              .loadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE,
                              .storeOp = VK_ATTACHMENT_STORE_OP_STORE,
                              .stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE,
                              .stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE,
                              .initialLayout = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,
                              .finalLayout = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,
                          })
                          .endAttachmentDescription()
                          .beginAttachmentReference()
                          .defineAttachmentReference({
                              .attachment = 0,
                              .layout = VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,
                          })
                          .endAttachmentReference()
                          .beginSubpassDescription()
                          .defineSubpassDescription({
                              .pipelineBindPoint = VK_PIPELINE_BIND_POINT_GRAPHICS,
                              .colorAttachmentIndices = {0},
                          })
                          .endSubpassDescription()
                          .build(device);

    // A target with layers gets a framebuffer per layer: view 0 is the whole image, view 1 + k its layer k.
    pass.framebuffers.assign(targets_.size(), {});
    for (uint32_t frameIndex = 0; frameIndex < targets_.size(); frameIndex++) {
        const auto image = findImage(entry.target, frameIndex);
        if (image == nullptr) throw std::runtime_error("Invalid full-screen pass target: " + entry.target.name);
        auto &framebuffers = pass.framebuffers[frameIndex];
        if (image->layer() == 1) {
            framebuffers.push_back(gpu::FramebufferBuilder{}
                                       .beginAttachment()
                                       .defineAttachment(image)
                                       .endAttachment()
                                       .build(device, pass.renderPass));
            continue;
        }
        for (uint32_t layer = 0; layer < image->layer(); layer++) {
            framebuffers.push_back(gpu::FramebufferBuilder{}
                                       .beginAttachment()
                                       .defineAttachment(image, static_cast<int>(layer + 1))
                                       .endAttachment()
                                       .build(device, pass.renderPass));
        }
    }
}

void RayTracingModule::collectShaders(Pass &entry,
                                      FullScreenPass &pass,
                                      std::vector<ShaderPack::ShaderCreateInfo> &requests) {
    const auto &config = pass.config;
    const uint32_t executionSet = shaderPack_->executionSet(kRuntimeResourceSet);
    // A cube target named without a face or layer is drawn face by face, with a pipeline each.
    const bool cube = entry.targetLayers == 6;
    const uint32_t pipelines = cube && !config.face.has_value() && !config.layer.has_value() ? 6u : 1u;
    for (uint32_t i = 0; i < pipelines; i++) {
        auto definitions = config.definitions;
        if (cube) definitions["FACE"] = std::to_string(config.face.value_or(i));
        requests.push_back(shaderRequest(config.fragmentShaderPath, VK_SHADER_STAGE_FRAGMENT_BIT,
                                         std::move(definitions), executionSet));
    }
}

void RayTracingModule::collectShaders(Pass &, ComputePass &pass, std::vector<ShaderPack::ShaderCreateInfo> &requests) {
    auto definitions = pass.config.definitions;
    // Rays go through opacity micromaps where the device has them.
    auto owner = framework_.lock();
    if (owner != nullptr && owner->device()->isOpacityMicromapEnabled()) {
        definitions["VPT_OMM_SUPPORTED"] = "1";
    }
    requests.push_back(shaderRequest(pass.config.computeShaderPath, VK_SHADER_STAGE_COMPUTE_BIT,
                                     std::move(definitions), shaderPack_->executionSet(kRuntimeResourceSet)));
}

void RayTracingModule::buildPass(Pass &entry, FullScreenPass &pass, ShaderList shaders) {
    auto device = framework_.lock()->device();
    const VkExtent2D extent = entry.targetExtent;
    pass.fragmentShaders.assign(shaders.begin(), shaders.end());
    pass.pipelines.resize(shaders.size());
    for (size_t i = 0; i < shaders.size(); i++) {
        pass.pipelines[i] = gpu::GraphicsPipelineBuilder{}
                                .defineRenderPass(pass.renderPass, 0)
                                .beginShaderStage()
                                .defineShaderStage(fullScreenVertexShader_, VK_SHADER_STAGE_VERTEX_BIT)
                                .defineShaderStage(pass.fragmentShaders[i], VK_SHADER_STAGE_FRAGMENT_BIT)
                                .endShaderStage()
                                .defineVertexInputState<void>()
                                .defineViewportScissorState({
                                    .viewport =
                                        {
                                            .x = 0.0f,
                                            .y = 0.0f,
                                            .width = static_cast<float>(extent.width),
                                            .height = static_cast<float>(extent.height),
                                            .minDepth = 0.0f,
                                            .maxDepth = 1.0f,
                                        },
                                    .scissor = {.offset = {.x = 0, .y = 0}, .extent = extent},
                                })
                                .beginColorBlendAttachmentState()
                                .defineDefaultColorBlendAttachmentState()
                                .endColorBlendAttachmentState()
                                .definePipelineLayout(descriptorTables_[0])
                                .build(device);
    }
}

void RayTracingModule::buildPass(Pass &, ComputePass &pass, ShaderList shaders) {
    pass.computeShader = shaders[0];
    pass.pipeline = gpu::ComputePipelineBuilder{}
                        .defineShader(pass.computeShader)
                        .definePipelineLayout(descriptorTables_[0])
                        .build(framework_.lock()->device());
}
