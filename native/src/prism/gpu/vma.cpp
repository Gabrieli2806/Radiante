#define VMA_IMPLEMENTATION
#include "prism/gpu/vma.hpp"

#include "prism/gpu/device.hpp"
#include "prism/gpu/instance.hpp"
#include "prism/gpu/physical_device.hpp"
#include "prism/util/logging.hpp"

#include <algorithm>
#include <cstdlib>
#include <stdexcept>

namespace gpu {
namespace {
constexpr VkDeviceSize kPhoneBlock = 32ull << 20;
}

VMA::VMA(std::shared_ptr<Instance> instance,
         std::shared_ptr<PhysicalDevice> physicalDevice,
         std::shared_ptr<Device> device) {
    VmaAllocatorCreateInfo info{};
    info.flags = VMA_ALLOCATOR_CREATE_BUFFER_DEVICE_ADDRESS_BIT;
    if (device->isMemoryBudgetEnabled()) info.flags |= VMA_ALLOCATOR_CREATE_EXT_MEMORY_BUDGET_BIT;
    info.physicalDevice = physicalDevice->vkPhysicalDevice();
    info.device = device->vkDevice();
    info.instance = instance->vkInstance();
    info.vulkanApiVersion = instance->apiVersion();

    // Its own 256 MB a block are for graphics cards. A phone's GPU shares the memory everything else is in, and Android ends
    // the game when that runs out: of the last block of each kind most was reserved for nothing.
    if (Device::mobile()) info.preferredLargeHeapBlockSize = kPhoneBlock;
    if (const char *megabytes = std::getenv("RADIANTE_MEMORY_BLOCK"); megabytes != nullptr) {
        info.preferredLargeHeapBlockSize = static_cast<VkDeviceSize>(std::max(1, std::atoi(megabytes))) << 20;
    }

    // VMA calls Vulkan through volk's function pointers, like the rest of the renderer; it keeps its own copy.
    VmaVulkanFunctions functions{};
    VkResult result = vmaImportVulkanFunctionsFromVolk(&info, &functions);
    if (result != VK_SUCCESS) {
        radiante::err() << "[VMA] failed to import the Vulkan functions from volk (" << result << ")" << std::endl;
        throw std::runtime_error("VMA could not import the Vulkan functions");
    }
    info.pVulkanFunctions = &functions;

    result = vmaCreateAllocator(&info, &allocator_);
    if (result != VK_SUCCESS) {
        radiante::err() << "[VMA] failed to create the allocator (" << result << ")" << std::endl;
        throw std::runtime_error("VMA allocator could not be made");
    }
}

VMA::~VMA() {
    vmaDestroyAllocator(allocator_);
}

float VMA::useOfBudget() const {
    VmaBudget budgets[VK_MAX_MEMORY_HEAPS]{};
    vmaGetHeapBudgets(allocator_, budgets);
    const VkPhysicalDeviceMemoryProperties *memory = nullptr;
    vmaGetMemoryProperties(allocator_, &memory);
    float most = 0.0f;
    for (uint32_t i = 0; memory != nullptr && i < memory->memoryHeapCount; i++) {
        if ((memory->memoryHeaps[i].flags & VK_MEMORY_HEAP_DEVICE_LOCAL_BIT) == 0 || budgets[i].budget == 0) continue;
        // A small window onto it the CPU writes through is no measure.
        if (memory->memoryHeaps[i].size < (VkDeviceSize{1} << 30)) continue;
        most = std::max(most, static_cast<float>(budgets[i].usage) / static_cast<float>(budgets[i].budget));
    }
    return most;
}

void VMA::logUse(const char *when) const {
    VmaBudget budgets[VK_MAX_MEMORY_HEAPS]{};
    vmaGetHeapBudgets(allocator_, budgets);
    VkDeviceSize used = 0, reserved = 0;
    uint32_t blocks = 0;
    for (const VmaBudget &heap : budgets) {
        used += heap.statistics.allocationBytes;
        reserved += heap.statistics.blockBytes;
        blocks += heap.statistics.blockCount;
    }
    radiante::err() << "[Memory] " << when << ": " << (used >> 20) << " MB used of " << (reserved >> 20)
                    << " MB reserved in " << blocks << " blocks" << std::endl;
}

VmaAllocator &VMA::allocator() {
    return allocator_;
}

} // namespace gpu
