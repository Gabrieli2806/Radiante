#include "prism/render/image_probe.hpp"

#include "prism/render/buffers.hpp"
#include "prism/render/pipeline.hpp"
#include "prism/render/render_framework.hpp"
#include "prism/render/renderer.hpp"
#include "prism/util/logging.hpp"

#include <glm/gtc/packing.hpp>

#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <filesystem>
#include <fstream>

namespace {

constexpr uint32_t kMaxWidth = 1024;
constexpr uint32_t kMaxHeight = 512;
constexpr uint32_t kReports = 120;
constexpr std::chrono::seconds kBetween{5};
// LightMeterBuffer of exposure.comp: 256 samples, then daylight and bedrockMeter.
constexpr VkDeviceSize kMeterSamples = 256 * 4 * sizeof(float);
constexpr VkDeviceSize kMeterBytes = kMeterSamples + 8 * sizeof(float);

struct Texel {
    uint32_t channels;
    uint32_t bytes; // of one channel
};

// The formats modules share; nothing for any other.
Texel texelOf(VkFormat format) {
    switch (format) {
        case VK_FORMAT_R16G16B16A16_SFLOAT: return {4, 2};
        case VK_FORMAT_R16G16_SFLOAT: return {2, 2};
        case VK_FORMAT_R16_SFLOAT: return {1, 2};
        case VK_FORMAT_R32G32B32A32_SFLOAT: return {4, 4};
        case VK_FORMAT_R32_SFLOAT: return {1, 4};
        case VK_FORMAT_R8G8B8A8_UNORM: return {4, 1};
        default: return {0, 0};
    }
}

// RADIANTE_IMAGE_PROBE=series:<image> keeps that image of every report under a number, not the last of all of them.
int seriesImage(const char *asked) {
    return std::strncmp(asked, "series:", 7) == 0 ? std::atoi(asked + 7) : -1;
}

float channelAt(const uint8_t *data, uint32_t bytes) {
    if (bytes == 1) return static_cast<float>(*data) / 255.0f;
    if (bytes == 2) {
        uint16_t half;
        std::memcpy(&half, data, sizeof(half));
        return glm::unpackHalf1x16(half);
    }
    float value;
    std::memcpy(&value, data, sizeof(value));
    return value;
}

} // namespace

void ImageProbe::record(Framework &framework,
                        gpu::CommandBuffer &commandBuffer,
                        WorldPipeline &pipeline,
                        uint32_t frameIndex) {
    static const char *const asked = std::getenv("RADIANTE_IMAGE_PROBE");
    if (asked == nullptr) return;
    static const int only = seriesImage(asked);
    if (slots_.size() <= frameIndex) slots_.resize(frameIndex + 1);
    Slot &slot = slots_[frameIndex];
    report(slot);

    const auto now = std::chrono::steady_clock::now();
    if (reports_ >= kReports || now - last_ < kBetween) return;
    last_ = now;
    reports_++;

    size_t size = 0;
    for (uint32_t i = 0; i < pipeline.sharedImageCount(); i++) {
        const auto image = pipeline.sharedImage(frameIndex, i);
        if (image == nullptr || (only >= 0 && i != static_cast<uint32_t>(only))) continue;
        const Texel texel = texelOf(image->vkFormat());
        if (texel.channels == 0) continue;
        const uint32_t width = std::min(kMaxWidth, image->width());
        const uint32_t height = std::min(kMaxHeight, image->height());
        slot.copies.push_back({i, width, height, {image->width(), image->height()}, image->vkFormat(), size});
        size += (static_cast<size_t>(width) * height * texel.channels * texel.bytes + 15) & ~size_t(15);
    }
    slot.meter = size;
    size += kMeterBytes;
    if (slot.buffer == nullptr || slot.buffer->size() < size) {
        slot.buffer = gpu::HostVisibleBuffer::create(framework.vma(), framework.device(), size,
                                                     VK_BUFFER_USAGE_TRANSFER_DST_BIT);
    }
    for (const Copy &copy : slot.copies) {
        const auto image = pipeline.sharedImage(frameIndex, copy.image);
        commandBuffer.sync({{image, gpu::ImageUsage::TransferSrc}});
        VkBufferImageCopy region{};
        region.bufferOffset = copy.offset;
        region.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
        region.imageOffset = {static_cast<int32_t>((copy.full.width - copy.width) / 2),
                              static_cast<int32_t>((copy.full.height - copy.height) / 2), 0};
        region.imageExtent = {copy.width, copy.height, 1};
        vkCmdCopyImageToBuffer(commandBuffer.vkCommandBuffer(), image->vkImage(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                               slot.buffer->vkBuffer(), 1, &region);
        commandBuffer.sync({{image, gpu::ImageUsage::General}});
    }
    commandBuffer.memoryBarrier(VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT, VK_ACCESS_2_MEMORY_WRITE_BIT,
                                VK_PIPELINE_STAGE_2_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_READ_BIT);
    const VkBufferCopy meter{0, slot.meter, kMeterBytes};
    vkCmdCopyBuffer(commandBuffer.vkCommandBuffer(), Renderer::instance().buffers()->lightMeterBuffer()->vkBuffer(),
                    slot.buffer->vkBuffer(), 1, &meter);
    commandBuffer.memoryBarrier(VK_PIPELINE_STAGE_2_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT,
                                VK_PIPELINE_STAGE_2_HOST_BIT, VK_ACCESS_2_HOST_READ_BIT);
}

void ImageProbe::report(Slot &slot) {
    if (slot.copies.empty()) return;
    slot.buffer->downloadFromBuffer();
    const auto *data = static_cast<const uint8_t *>(slot.buffer->mappedPtr());
    std::ostream &log = radiante::err();
    float meter[8];
    std::memcpy(meter, data + slot.meter + kMeterSamples, sizeof(meter));
    const std::filesystem::path folder = Renderer::folderPath / "probe";
    const bool series = seriesImage(std::getenv("RADIANTE_IMAGE_PROBE")) >= 0;
    const std::string numbered = series ? std::to_string(reports_) + "_" : "";
    if (series) log << "[Probe] kept " << reports_ << "\n";
    {
        // What each of the 16 by 16 cells read: the cube root of the light, and its weight.
        std::error_code error;
        std::filesystem::create_directories(folder, error);
        std::ofstream file(folder / (numbered + "meter.raw"), std::ios::binary | std::ios::trunc);
        file.write(reinterpret_cast<const char *>(data + slot.meter), static_cast<std::streamsize>(kMeterSamples));
    }
    log << "[Probe] metered " << meter[4] << " stops, curve " << meter[5] << ", day " << meter[0] << ", held at " << meter[1]
        << "\n";
    for (const Copy &copy : slot.copies) {
        const Texel texel = texelOf(copy.format);
        double sum[4] = {};
        float highest[4] = {-1e30f, -1e30f, -1e30f, -1e30f};
        uint32_t bad = 0;
        uint32_t set = 0; // texels that are not all zero, and the corner farthest from the origin they reach
        uint32_t farX = 0;
        uint32_t farY = 0;
        const uint32_t texels = copy.width * copy.height;
        for (uint32_t t = 0; t < texels; t++) {
            bool finite = true;
            bool zero = true;
            for (uint32_t c = 0; c < texel.channels; c++) {
                const float value = channelAt(
                    data + copy.offset + (static_cast<size_t>(t) * texel.channels + c) * texel.bytes, texel.bytes);
                if (!std::isfinite(value)) {
                    finite = false;
                    continue;
                }
                zero = zero && value == 0.0f;
                sum[c] += value;
                highest[c] = std::max(highest[c], value);
            }
            if (!finite) bad++;
            if (!zero) {
                set++;
                farX = std::max(farX, t % copy.width);
                farY = std::max(farY, t / copy.width);
            }
        }
        // The texels as they are, for a look at the whole picture on a PC: width, height and format, then the rows.
        {
            std::ofstream file(folder / (numbered + std::to_string(copy.image) + ".raw"), std::ios::binary | std::ios::trunc);
            const uint32_t header[3] = {copy.width, copy.height, static_cast<uint32_t>(copy.format)};
            file.write(reinterpret_cast<const char *>(header), sizeof(header));
            file.write(reinterpret_cast<const char *>(data + copy.offset),
                       static_cast<std::streamsize>(static_cast<size_t>(texels) * texel.channels * texel.bytes));
        }
        log << "[Probe] image " << copy.image << " " << copy.full.width << "x" << copy.full.height << " format "
            << copy.format << ": mean";
        for (uint32_t c = 0; c < texel.channels; c++) log << " " << sum[c] / texels;
        log << ", max";
        for (uint32_t c = 0; c < texel.channels; c++) log << " " << highest[c];
        log << ", not numbers " << bad << ", not zero " << set << " of " << texels << " up to " << farX << " " << farY
            << "\n";
    }
    log << std::flush;
    slot.copies.clear();
}
