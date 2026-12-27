#pragma once

#include "prism/all_extern.hpp"

#include <string>
#include <unordered_set>

namespace gpu {
class Instance;

// How a GPU can trace rays for the renderer. The values are what Java's RendererProxy.tracingSupport reads.
enum class TracingSupport : int {
    None = 0,
    // Acceleration structures and ray queries only, as on phones: rays are traced inside compute shaders.
    RayQuery = 1,
    // Ray tracing pipelines, with their hit and miss shaders: what the path tracer is written for.
    Pipeline = 2,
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
    const VkPhysicalDeviceRayTracingPipelinePropertiesKHR &rayTracingProperties() const;
    const VkPhysicalDeviceAccelerationStructurePropertiesKHR &accelerationStructProperties() const;

    // How a GPU can trace. Either way needs acceleration structures, synchronization2 and buffer device addresses.
    // RADIANTE_NO_RT_PIPELINE leaves ray tracing pipelines out, to try the ray query path on a PC.
    static TracingSupport tracingSupport(VkPhysicalDevice device);
    // Whether it binds as many descriptor sets at once as a frame traced with ray queries needs.
    static bool bindsRayQueryFrame(VkPhysicalDevice device);
    // Whether a GPU can run the path tracer. Minecraft passes over GPUs that cannot.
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
    VkPhysicalDeviceRayTracingPipelinePropertiesKHR rayTracingProperties_{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_RAY_TRACING_PIPELINE_PROPERTIES_KHR};
    VkPhysicalDeviceAccelerationStructurePropertiesKHR accelerationStructProperties_{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_ACCELERATION_STRUCTURE_PROPERTIES_KHR};
};
} // namespace gpu
