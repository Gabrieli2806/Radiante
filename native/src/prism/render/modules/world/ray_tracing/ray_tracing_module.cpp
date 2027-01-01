#include "prism/render/modules/world/ray_tracing/ray_tracing_internal.hpp"

#include "prism/render/chunks.hpp"

#include <filesystem>
#include <fstream>
#include <iterator>

// The ray tracing module's set-up and build steps. Its passes are in ray_tracing_passes.cpp, what it does each
// frame in ray_tracing_frames.cpp.

// ---- RayTracingModule: setup

RayTracingModule::RayTracingModule() = default;

void RayTracingModule::init(std::shared_ptr<Framework> framework, std::shared_ptr<WorldPipeline> worldPipeline) {
    WorldModule::init(framework, worldPipeline);
    targets_.assign(framework->swapchain()->imageCount(), TargetImages{});
    worldPrepare_ = WorldPrepare::create(framework);
}

bool RayTracingModule::setOrCreateInputImages(std::vector<std::shared_ptr<gpu::DeviceLocalImage>> &,
                                              std::vector<VkFormat> &,
                                              uint32_t) {
    return true;
}

bool RayTracingModule::setOrCreateOutputImages(std::vector<std::shared_ptr<gpu::DeviceLocalImage>> &images,
                                               std::vector<VkFormat> &formats,
                                               uint32_t frameIndex) {
    if (frameIndex >= targets_.size() || images.size() != outputImageNum || formats.size() != outputImageNum) {
        return false;
    }

    std::optional<VkExtent2D> size;
    for (const auto &image : images) {
        if (image == nullptr) continue;
        if (!size.has_value()) {
            size = VkExtent2D{image->width(), image->height()};
        } else if (image->width() != size->width || image->height() != size->height) {
            return false;
        }
    }
    if (!size.has_value()) return false;

    auto framework = framework_.lock();
    for (size_t i = 0; i < images.size(); i++) {
        if (images[i] == nullptr) {
            // Every module that reads an output is built by now and has made it: this one nobody reads, and it is as
            // small as an image can be.
            const bool unread = i != 0;
            images[i] = gpu::DeviceLocalImage::create(
                framework->device(), framework->vma(), false, unread ? 1 : size->width, unread ? 1 : size->height, 1,
                formats[i],
                VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT);
        }
        targets_[frameIndex][i] = images[i];
    }
    return true;
}

std::string RayTracingModule::getAttributes(const std::vector<std::string> &attributes, const std::string &language) {
    std::string packPath;
    for (size_t i = 0; i + 1 < attributes.size(); i += 2) {
        if (attributes[i] == kShaderPackPathAttribute) {
            packPath = attributes[i + 1];
            break;
        }
    }
    const ShaderPackLoader::LoadResult loaded =
        ShaderPackLoader::load(std::filesystem::path(packPath), builtInShaderPackPath(), language);

    nlohmann::json result = nlohmann::json::object();
    result["attributes"] = nlohmann::json::array();
    result["translations"] = nlohmann::json::object();
    if (!loaded.success) return result.dump();

    for (const auto &attribute : loaded.shaderPack.attributes) {
        nlohmann::json entry = {
            {"name", attribute.name},
            {"type", attribute.type},
            {"default_value", attribute.defaultValue},
        };
        // Tells Java the setting can change without a rebuild (Pipeline.setRuntimeAttribute).
        if (attribute.runtime) entry["runtime"] = true;
        result["attributes"].push_back(std::move(entry));
    }
    for (const auto &[key, value] : loaded.shaderPack.translations) result["translations"][key] = value;
    // The views /radiante debug view offers with this pack (Pipeline.availableDebugViews).
    result["debug_views"] = nlohmann::json::array();
    for (const auto &view : loaded.shaderPack.debugViews) result["debug_views"].push_back(view.name);
    return result.dump();
}

void RayTracingModule::setAttributes(int attributeCount, std::vector<std::string> &attributeKVs) {
    const size_t pairs = std::min(static_cast<size_t>(std::max(attributeCount, 0)), attributeKVs.size() / 2);
    // Of a key given more than once, the last value counts.
    const auto valueOf = [&](std::string_view key) -> const std::string * {
        for (size_t i = pairs; i-- > 0;) {
            if (attributeKVs[2 * i] == key) return &attributeKVs[2 * i + 1];
        }
        return nullptr;
    };

    Settings settings;
    if (const std::string *value = valueOf(kShaderPackPathAttribute)) settings.shaderPackPath = *value;
    if (const std::string *value = valueOf(kUseJitterAttribute)) settings.jitter = *value == kTrue;
    settings_ = settings;
    Renderer::instance().buffers()->setUseJitter(settings_.jitter);
}

bool RayTracingModule::setRuntimeAttribute(const std::string &key, const std::string &value) {
    if (key == kUseJitterAttribute) {
        settings_.jitter = value == kTrue;
        Renderer::instance().buffers()->setUseJitter(settings_.jitter);
        return true;
    }
    return false;
}

void RayTracingModule::noteShaderPackRuntimeChange() {
    if (auto found = globalVariables_.find("VPT_TRANS_LUT_READY"); found != globalVariables_.end()) {
        found->second = "false";
    }
}

ShaderPrewarm::Work RayTracingModule::preparePrewarm(const std::vector<std::string> &attributeKVs) {
    auto framework = framework_.lock();
    if (framework == nullptr || shaderPack_ == nullptr) return {};
    if (descriptorTables_.empty() || descriptorTables_[0] == nullptr) return {};
    // The defines are worked out as ShaderPack::initialize will, from the same pack's attribute list.
    const ShaderPack::BuildConfig config = ShaderPack::buildConfigFromRayTracingAttributes(attributeKVs);
    if (config.shaderPackPath != settings_.shaderPackPath) return {};
    auto definitions =
        ShaderPackLoader::buildAttributeDefinitions(shaderPack_->shaderPack().attributes, config.staticAttributes);
    ShaderPackLoader::addDebugViewDefinitions(shaderPack_->shaderPack().debugViews, config.debugView, definitions);
    ShaderPackLoader::addResourceDefinitions(shaderPack_->shaderPack(), definitions);

    // Fresh passes with only their configuration, so collectShaders asks for exactly what the rebuild's own passes
    // will and nothing built for the frames is shared.
    std::vector<Pass> passes;
    std::vector<ShaderPack::ShaderCreateInfo> requests;
    passes.reserve(passes_.size());
    for (const Pass &built : passes_) {
        Pass &entry = passes.emplace_back();
        entry.name = built.name;
        entry.target = built.target;
        entry.targetExtent = built.targetExtent;
        entry.targetLayers = built.targetLayers;
        std::visit(
            [&](const auto &source) {
                using PassType = typename std::decay_t<decltype(source)>::element_type;
                auto pass = std::make_shared<PassType>();
                pass->config = source->config;
                collectShaders(entry, *pass, requests);
                entry.pass = std::move(pass);
            },
            built.pass);
    }

    // Only the shaders: the driver makes a compute or full-screen pipeline of one in milliseconds, in the rebuild.
    return [shaderPack = shaderPack_, device = framework->device(), requests = std::move(requests),
            definitions = std::move(definitions)](ShaderPrewarm::Progress &progress) {
        const auto shaders = shaderPack->createShaders(
            device, requests, definitions,
            {.done = &progress.shadersDone, .total = &progress.shadersTotal, .cancel = &progress.cancel});
        if (progress.cancel.load()) return;
        if (shaders.size() != requests.size()) throw std::runtime_error("prewarm shader count mismatch");
    };
}

void RayTracingModule::build() {
    StepTimer timer("[RayTracing build]");
    loadShaderPack();
    timer.step("loadShaderPack");

    executionVariableConfigs_.clear();
    globalVariables_.clear();
    shaderPack_->copyStageExecutionState(ShaderPackLoader::Stage::RayTracing, executionVariableConfigs_,
                                         globalVariables_);
    timer.step("initExecutionVariables");

    worldPrepare_->build();
    timer.step("worldPrepare build");
    initDescriptorTables();
    timer.step("initDescriptorTables");
    initRuntimeResources();
    timer.step("initRuntimeResources");
    initPipelines();
    timer.step("initPipelines");
    initContexts();
    gpu::diagnostics::restartFirstFrames();
    timer.step("initContexts");
}

std::vector<std::shared_ptr<WorldModuleContext>> &RayTracingModule::contexts() {
    return contexts_;
}

void RayTracingModule::bindTexture(std::shared_ptr<gpu::Sampler> sampler,
                                   std::shared_ptr<gpu::DeviceLocalImage> image,
                                   int index) {
    for (const auto &table : descriptorTables_) {
        if (table == nullptr) continue;
        table->bindSamplerImage(sampler, image, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, kTextureSet, 0,
                                static_cast<uint32_t>(index));
    }
}

void RayTracingModule::preClose() {
    Chunks::setPackWindShader(nullptr);
    contexts_.clear();
    passes_.clear();
    passIndices_.clear();
    executionVariableConfigs_.clear();
    globalVariables_.clear();
    worldPrepare_ = nullptr;
    shaderPack_ = nullptr;
}

// ---- RayTracingModule: build steps

void RayTracingModule::loadShaderPack() {
    auto worldPipeline = worldPipeline_.lock();
    shaderPack_ = worldPipeline != nullptr ? worldPipeline->shaderPack() : nullptr;
    if (shaderPack_ == nullptr) {
        radiante::err() << "[Ray Tracing] Failed to get shared shader pack runtime." << std::endl;
        throw std::runtime_error("the world pipeline has no shader pack");
    }
}

void RayTracingModule::initDescriptorTables() {
    auto framework = framework_.lock();
    descriptorTables_.assign(targets_.size(), nullptr);
    for (uint32_t frameIndex = 0; frameIndex < targets_.size(); frameIndex++) {
        gpu::DescriptorTableBuilder builder;
        defineSet(builder, kTextureBindings);
        defineSet(builder, kSceneBindings);
        defineSet(builder, kUniformBindings);
        defineSet(builder, kOutputBindings);
        defineSet(builder, kReservedBindings);
        shaderPack_->defineRuntimeResourceDescriptorSet(builder, kAllStages, kAllStages, kAllStages);
        shaderPack_->defineExecutionDescriptorSet(builder, ShaderPackLoader::Stage::RayTracing, kAllStages);

        auto table = builder.build(framework->device());
        for (uint32_t output = 0; output < outputImageNum; output++) {
            table->bindImage(targets_[frameIndex][output], VK_IMAGE_LAYOUT_GENERAL, kOutputSet, output);
        }
        descriptorTables_[frameIndex] = std::move(table);
    }
}

void RayTracingModule::initRuntimeResources() {
    auto framework = framework_.lock();
    fullScreenVertexShader_ =
        gpu::Shader::create(framework->device(), (Renderer::folderPath / "shaders/full_screen_vert.spv").string());

    // The pack's textures are sized relative to the radiance output; its buffers may also depend on the scene.
    const auto &expressionVariables = updateExpressionVariables();
    const std::shared_ptr<gpu::DeviceLocalImage> radiance = targets_.empty() ? nullptr : targets_[0][0];
    if (radiance != nullptr) {
        shaderPack_->setRuntimeResourceExpressionVariables(expressionVariables);
        shaderPack_->ensureRuntimeResources(radiance->width(), radiance->height());
    }
    shaderPack_->setRuntimeResourceExpressionVariables(expressionVariables);
    shaderPack_->refreshRuntimeBuffers();
    for (uint32_t frameIndex = 0; frameIndex < descriptorTables_.size(); frameIndex++) {
        shaderPack_->bindRuntimeResources(descriptorTables_[frameIndex], kRuntimeResourceSet, frameIndex);
    }
}

namespace {

constexpr const char *kWindPass = "world/wind/wind_displace.comp";

// Whether the pack replaces hooks/wind.glsl: the default file says that it is the default.
bool changesWind(const std::filesystem::path &pack) {
    std::ifstream stream(pack / "hooks/wind.glsl", std::ios::binary);
    if (!stream.is_open() || !std::filesystem::exists(pack / kWindPass)) return false;
    const std::string hook{std::istreambuf_iterator<char>(stream), std::istreambuf_iterator<char>()};
    return hook.find("RADIANTE_HOOK_WIND_DEFAULT") == std::string::npos;
}

} // namespace

void RayTracingModule::initPipelines() {
    StepTimer timer("[RayTracing initPipelines]");
    const ShaderPackLoader::ShaderPack &pack = shaderPack_->shaderPack();
    auto framework = framework_.lock();
    const auto executionBuffer = ShaderPack::createExecutionBuffer(
        framework->device(), framework->vma(), pack.rayTracingExecution.variables.size() * sizeof(float));

    passes_.clear();
    passIndices_.clear();
    for (const auto &config : pack.passes) {
        if (config.stage == ShaderPackLoader::Stage::RayTracing) addPass(config, executionBuffer);
    }
    timer.step("create all passes");

    // Every pass's shaders are compiled in one batch; each pass then takes its own range of it.
    std::vector<ShaderPack::ShaderCreateInfo> requests;
    for (Pass &entry : passes_) {
        entry.firstShader = requests.size();
        std::visit([&](auto &pass) { collectShaders(entry, *pass, requests); }, entry.pass);
        entry.shaderCount = requests.size() - entry.firstShader;
    }
    // A pack that changes how the wind moves the plants brings the pass that moves them as well.
    const size_t windShader = requests.size();
    const bool packWind = changesWind(pack.rootPath);
    if (packWind) {
        requests.push_back({.path = pack.rootPath / kWindPass, .stage = VK_SHADER_STAGE_COMPUTE_BIT, .definitions = {}});
    }
    timer.step("collect shader requests");

    auto device = framework_.lock()->device();
#ifdef DEBUG
    ShaderPack::ShaderBatchStats stats;
    const std::vector<std::shared_ptr<gpu::Shader>> shaders = shaderPack_->createShaders(device, requests, &stats);
    std::string compiled = "build shader modules (" + std::to_string(stats.requestCount) + " requests, " +
                           std::to_string(stats.uniqueShaderCount) + " unique, " +
                           std::to_string(stats.cacheHitCount) + " cache hits, " +
                           std::to_string(stats.cacheMissCount) + " compiled";
    if (stats.cacheReadFailureCount > 0) {
        compiled += ", " + std::to_string(stats.cacheReadFailureCount) + " cache read failures";
    }
    timer.step(compiled + ")");
#else
    const std::vector<std::shared_ptr<gpu::Shader>> shaders = shaderPack_->createShaders(device, requests);
#endif
    if (shaders.size() != requests.size()) throw std::runtime_error("ray tracing shader offset count mismatch");
    Chunks::setPackWindShader(packWind ? shaders[windShader] : nullptr);

    Pipeline::rebuildPassesTotal.fetch_add(static_cast<uint32_t>(passes_.size()));
    // On a phone one at a time: its driver needs a great deal of memory for each.
    prism::parallelFor(
        passes_.size(),
        [&](size_t index) {
            Pass &entry = passes_[index];
            const ShaderList passShaders(shaders.data() + entry.firstShader, entry.shaderCount);
            std::visit([&](auto &pass) { buildPass(entry, *pass, passShaders); }, entry.pass);
            Pipeline::rebuildPassesDone.fetch_add(1);
        },
        "PRISM_RT_PIPELINE_BUILD_THREADS", gpu::Device::mobile() ? 1u : 0u);
    timer.step("build all passes");
}

void RayTracingModule::initContexts() {
    auto framework = framework_.lock();
    auto worldPipeline = worldPipeline_.lock();
    const uint32_t frameCount = framework->swapchain()->imageCount();
    contexts_.clear();
    contexts_.reserve(frameCount);
    for (uint32_t frameIndex = 0; frameIndex < frameCount; frameIndex++) {
        contexts_.push_back(RayTracingModuleContext::create(framework->contexts()[frameIndex],
                                                            worldPipeline->contexts()[frameIndex],
                                                            shared_from_this()));
    }
}
