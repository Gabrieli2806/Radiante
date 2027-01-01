#pragma once

#include "prism/all_extern.hpp"

#include <string>
#include <unordered_set>

namespace gpu {
class Instance;

// Whether a GPU can trace rays for the renderer, which does it inside compute shaders (ray queries), and which kind it
// is. The values are what Java's RendererProxy.tracingSupport reads.
enum class TracingSupport : int {
    None = 0,
    // A phone's: it has little memory and heats up, so more is held down on it.
    Phone = 1,
    Full = 2,
};

// The GPU Minecraft picked: the queue families its main and secondary queues come from, and the properties and limits
// the renderer sizes its work by (read once).
class PhysicalDevice : public SharedObject<PhysicalDevice> {
  public:
    PhysicalDevice(std::shared_ptr<Instance> instance,
                   VkPhysicalDevice physicalDevice,
                   uint32_t mainQueueFamily,
                   uint32_t secondaryQueueFamily);

    VkPhysicalDevice &vkPhysicalDevice();
    uint32_t mainQueueIndex() const;
    uint32_t secondaryQueueIndex() const;

    const VkPhysicalDeviceProperties &properties() const;
    const VkPhysicalDeviceAccelerationStructurePropertiesKHR &accelerationStructProperties() const;

    // Whether a GPU can trace: acceleration structures, ray queries, synchronization2, buffer device addresses and as
    // many descriptor sets at once as Radiante Flux's passes bind. Outside Android a GPU counts as a phone's when it has
    // no ray tracing pipelines, which every graphics card with ray queries does; RADIANTE_AS_PHONE makes a PC one.
    static TracingSupport tracingSupport(VkPhysicalDevice device);
    // Whether a GPU can trace and is no phone's. Minecraft passes over GPUs that cannot.
    static bool isRayTracingCapable(VkPhysicalDevice device);
    // Writes what the renderer looks for on a GPU to the log, a line for each thing, with whether it is there.
    static void logSupport(VkPhysicalDevice device);
    // The device extensions a GPU offers.
    static std::unordered_set<std::string> extensionNames(VkPhysicalDevice device);

  private:
    std::shared_ptr<Instance> instance_;

    VkPhysicalDevice physicalDevice_;
    uint32_t mainQueueIndex_;
    uint32_t secondaryQueueIndex_;

    VkPhysicalDeviceProperties properties_{};
    VkPhysicalDeviceAccelerationStructurePropertiesKHR accelerationStructProperties_{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_ACCELERATION_STRUCTURE_PROPERTIES_KHR};
};
} // namespace gpu
