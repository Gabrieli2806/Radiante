#include "prism/render/pack_sky.hpp"

#include "prism/render/gpu_profiler.hpp"
#include "prism/render/render_framework.hpp"
#include "prism/render/renderer.hpp"
#include "prism/render/textures.hpp"
#include "prism/util/logging.hpp"

#include <exception>
#include <filesystem>
#include <fstream>
#include <string>
#include <system_error>
#include <utility>

namespace {

constexpr uint32_t kGroupSize = 8;

uint32_t groups(uint32_t texels) {
    return (texels + kGroupSize - 1) / kGroupSize;
}

} // namespace

PackSky::PackSky(std::shared_ptr<Framework> framework) : framework_(std::move(framework)) {}

PackSky::~PackSky() {
    for (std::thread &compiler : compilers_) compiler.join();
}

void PackSky::setSource(std::string source, uint32_t textureId, uint32_t pixels) {
    auto framework = framework_.lock();
    std::scoped_lock lock(mutex_);
    // Frames in flight keep what they use: pipelines, tables and images retire by themselves.
    generation_++;
    error_.clear();
    const auto device = framework != nullptr ? framework->device() : nullptr;
    if (!source.empty() && device != nullptr && faces_ != nullptr && textureId_ == textureId && pixels_ == pixels) {
        state_.store(State::Compiling, std::memory_order_release);
        compilers_.emplace_back(&PackSky::compile, this, std::move(source), generation_, device, table_);
        return;
    }
    pipeline_ = nullptr;
    shown_ = false;
    if (source.empty() || framework == nullptr) {
        faces_ = nullptr;
        picture_ = nullptr;
        state_.store(State::None, std::memory_order_release);
        return;
    }
    textureId_ = textureId;
    pixels_ = pixels;
    gpu::ImageDesc desc;
    desc.width = pixels * 3;
    desc.height = pixels * 2 + 1;
    desc.format = VK_FORMAT_R16G16B16A16_SFLOAT;
    desc.usage = VK_IMAGE_USAGE_STORAGE_BIT;
    faces_ = gpu::DeviceLocalImage::create(device, framework->vma(), desc);
    desc.height = pixels * 2;
    desc.format = VK_FORMAT_R8G8B8A8_UNORM;
    desc.usage = VK_IMAGE_USAGE_STORAGE_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT;
    picture_ = gpu::DeviceLocalImage::create(device, framework->vma(), desc);
    table_ = gpu::DescriptorTableBuilder{}
                 .beginDescriptorLayoutSet()
                 .beginDescriptorLayoutSetBinding()
                 .defineDescriptorLayoutSetBinding({
                     .binding = 0,
                     .descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_IMAGE,
                     .descriptorCount = 1,
                     .stageFlags = VK_SHADER_STAGE_COMPUTE_BIT,
                 })
                 .defineDescriptorLayoutSetBinding({
                     .binding = 1,
                     .descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_IMAGE,
                     .descriptorCount = 1,
                     .stageFlags = VK_SHADER_STAGE_COMPUTE_BIT,
                 })
                 .endDescriptorLayoutSetBinding()
                 .endDescriptorLayoutSet()
                 .definePushConstant({
                     .stageFlags = VK_SHADER_STAGE_COMPUTE_BIT,
                     .offset = 0,
                     .size = sizeof(Constants),
                 })
                 .build(device);
    // The images are the same for every frame, so the table is written once.
    table_->bindImage(faces_, VK_IMAGE_LAYOUT_GENERAL, 0, 0);
    table_->bindImage(picture_, VK_IMAGE_LAYOUT_GENERAL, 0, 1);
    state_.store(State::Compiling, std::memory_order_release);
    compilers_.emplace_back(&PackSky::compile, this, std::move(source), generation_, device, table_);
}

void PackSky::compile(std::string source,
                      uint32_t generation,
                      std::shared_ptr<gpu::Device> device,
                      std::shared_ptr<gpu::DescriptorTable> table) {
    std::string error;
    try {
        // A failure is the pack's, and Java's to tell: the renderer's own log would read as Radiante's.
        const gpu::Shader::QuietErrors quiet;
        const std::filesystem::path folder = Renderer::folderPath / "temp/pack_sky";
        std::filesystem::create_directories(folder);
        const std::filesystem::path file = folder / ("pack_sky_" + std::to_string(generation) + ".comp");
        {
            std::ofstream stream(file, std::ios::binary | std::ios::trunc);
            stream << source;
            if (!stream) throw std::runtime_error("cannot write " + file.string());
        }
        auto compiled = gpu::Shader::compileGlslToSpv(file.string(), VK_SHADER_STAGE_COMPUTE_BIT, {}, {}, "",
                                                      Renderer::folderPath / "cache/shaders");
        auto shader = gpu::Shader::create(device, std::move(compiled));
        auto pipeline = gpu::ComputePipelineBuilder{}.defineShader(shader).definePipelineLayout(table).build(device);
        std::error_code ignored;
        std::filesystem::remove(file, ignored);
        std::scoped_lock lock(mutex_);
        if (generation != generation_) return;
        pipeline_ = std::move(pipeline);
        state_.store(State::Ready, std::memory_order_release);
    } catch (const std::exception &exception) {
        error = exception.what();
        if (error.empty()) error = "unknown error";
    }
    if (!error.empty()) {
        std::scoped_lock lock(mutex_);
        if (generation != generation_) return;
        error_ = std::move(error);
        state_.store(State::Failed, std::memory_order_release);
    }
}

std::string PackSky::error() {
    std::scoped_lock lock(mutex_);
    return error_;
}

void PackSky::setFrame(int32_t work, float signal, float seconds, const glm::vec3 &fog, VkImage picture) {
    std::scoped_lock lock(mutex_);
    shown_ = work == kFunction || work == kPicture;
    // One no frame has taken yet, as none was traced, still waits.
    if (picture != VK_NULL_HANDLE || work != kPicture) minecraftPicture_ = picture;
    frame_ = {
        .fog = glm::vec4(fog, 1.0f),
        .signal = signal,
        .seconds = seconds,
        .pixels = static_cast<int32_t>(pixels_),
        .work = work,
    };
}

void PackSky::record(const std::shared_ptr<gpu::CommandBuffer> &commandBuffer) {
    std::scoped_lock lock(mutex_);
    if (!shown_ || pipeline_ == nullptr || faces_ == nullptr) return;
    auto textures = Renderer::instance().textures();
    auto target = textures != nullptr ? textures->texture(textureId_) : nullptr;
    if (target == nullptr || target->width() != faces_->width() || target->height() != faces_->height() ||
        target->vkFormat() != faces_->vkFormat()) {
        return;
    }

    if (frame_.work == kPicture && minecraftPicture_ == VK_NULL_HANDLE) return; // the faces have it

    const VkCommandBuffer commands = commandBuffer->vkCommandBuffer();
    if (frame_.work == kPicture) {
        // Minecraft keeps its textures in the GENERAL layout all their life, and has just drawn this one.
        VkMemoryBarrier2 drawn{VK_STRUCTURE_TYPE_MEMORY_BARRIER_2};
        drawn.srcStageMask = VK_PIPELINE_STAGE_2_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT;
        drawn.srcAccessMask = VK_ACCESS_2_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_2_TRANSFER_WRITE_BIT;
        drawn.dstStageMask = VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT;
        drawn.dstAccessMask = VK_ACCESS_2_TRANSFER_READ_BIT;
        VkDependencyInfo dependency{VK_STRUCTURE_TYPE_DEPENDENCY_INFO};
        dependency.memoryBarrierCount = 1;
        dependency.pMemoryBarriers = &drawn;
        vkCmdPipelineBarrier2(commands, &dependency);
        commandBuffer->sync({{picture_, gpu::ImageUsage::TransferDst, 0, true}});
        const VkImageSubresourceLayers color{VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        const VkImageCopy whole{
            .srcSubresource = color,
            .dstSubresource = color,
            .extent = {picture_->width(), picture_->height(), 1},
        };
        vkCmdCopyImage(commands, minecraftPicture_, VK_IMAGE_LAYOUT_GENERAL, picture_->vkImage(),
                       VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &whole);
        minecraftPicture_ = VK_NULL_HANDLE;
    }
    // Bound even while it is the function that draws, which leaves it alone.
    commandBuffer->sync({{picture_, gpu::ImageUsage::Storage, VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT},
                         {faces_, gpu::ImageUsage::Storage, VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT}});
    commandBuffer->bindDescriptorTable(table_, VK_PIPELINE_BIND_POINT_COMPUTE)->bindComputePipeline(pipeline_);
    const auto dispatch = [&](uint32_t x, uint32_t y) {
        vkCmdPushConstants(commands, table_->vkPipelineLayout(), VK_SHADER_STAGE_COMPUTE_BIT, 0, sizeof(frame_), &frame_);
        vkCmdDispatch(commands, x, y, 1);
    };
    dispatch(groups(pixels_ * 3), groups(pixels_ * 2));
    commandBuffer->memoryBarrier(VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT, VK_ACCESS_2_SHADER_WRITE_BIT,
                                 VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT,
                                 VK_ACCESS_2_SHADER_READ_BIT | VK_ACCESS_2_SHADER_WRITE_BIT);
    // A frame Java says nothing about is drawn as the one before.
    const int32_t work = frame_.work;
    frame_.work = kMean;
    dispatch(1, 1);
    frame_.work = work;

    commandBuffer->sync({{faces_, gpu::ImageUsage::TransferSrc}, {target, gpu::ImageUsage::TransferDst, 0, true}});
    const VkImageSubresourceLayers layers{VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    const VkImageCopy copy{
        .srcSubresource = layers,
        .dstSubresource = layers,
        .extent = {faces_->width(), faces_->height(), 1},
    };
    vkCmdCopyImage(commands, faces_->vkImage(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, target->vkImage(),
                   VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &copy);
    commandBuffer->sync({{target, gpu::ImageUsage::Sampled}});
    GpuProfiler::mark(commands, "rt:pack_sky");
}
