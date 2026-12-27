#include "prism/gpu/physical_device.hpp"

#include "prism/gpu/instance.hpp"
#include "prism/util/logging.hpp"

#include <cstdlib>
#include <ostream>
#include <vector>

namespace gpu {

PhysicalDevice::PhysicalDevice(std::shared_ptr<Instance> instance,
                               VkPhysicalDevice physicalDevice,
                               uint32_t mainQueueFamily,
                               uint32_t secondaryQueueFamily)
    : instance_(std::move(instance)),
      physicalDevice_(physicalDevice),
      mainQueueIndex_(mainQueueFamily),
      secondaryQueueIndex_(secondaryQueueFamily) {
    VkPhysicalDeviceProperties2 properties{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2, &rayTracingProperties_};
    rayTracingProperties_.pNext = &accelerationStructProperties_;
    vkGetPhysicalDeviceProperties2(physicalDevice_, &properties);
    // Each is read on its own; none stays chained to another.
    rayTracingProperties_.pNext = nullptr;
    properties_ = properties.properties;

    radiante::out() << "[PhysicalDevice] using " << properties_.deviceName << " (main queue family " << mainQueueIndex_
                    << ", secondary queue family " << secondaryQueueIndex_ << ")" << std::endl;
}

VkPhysicalDevice &PhysicalDevice::vkPhysicalDevice() {
    return physicalDevice_;
}

uint32_t PhysicalDevice::mainQueueIndex() const {
    return mainQueueIndex_;
}

uint32_t PhysicalDevice::secondaryQueueIndex() const {
    return secondaryQueueIndex_;
}

const VkPhysicalDeviceProperties &PhysicalDevice::properties() const {
    return properties_;
}

const VkPhysicalDeviceRayTracingPipelinePropertiesKHR &PhysicalDevice::rayTracingProperties() const {
    return rayTracingProperties_;
}

const VkPhysicalDeviceAccelerationStructurePropertiesKHR &PhysicalDevice::accelerationStructProperties() const {
    return accelerationStructProperties_;
}

namespace {

// What decides how a GPU can trace, as its driver reports it.
struct TracingFeatures {
    bool accelerationStructure = false;
    bool rayQuery = false;
    bool rayTracingPipeline = false;
    bool synchronization2 = false;
    bool bufferDeviceAddress = false;
};

TracingFeatures tracingFeatures(VkPhysicalDevice device, const std::unordered_set<std::string> &extensions) {
    VkPhysicalDeviceVulkan12Features vulkan12{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES};
    VkPhysicalDeviceVulkan13Features vulkan13{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES, &vulkan12};
    VkPhysicalDeviceAccelerationStructureFeaturesKHR accelerationStructure{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_ACCELERATION_STRUCTURE_FEATURES_KHR};
    VkPhysicalDeviceRayQueryFeaturesKHR rayQuery{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_RAY_QUERY_FEATURES_KHR};
    VkPhysicalDeviceRayTracingPipelineFeaturesKHR rayTracingPipeline{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_RAY_TRACING_PIPELINE_FEATURES_KHR};
    VkPhysicalDeviceFeatures2 features{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2, &vulkan13};
    // An extension's structure is only asked about where the extension is there.
    const auto ask = [&](const char *extension, auto &structure) {
        if (!extensions.contains(extension)) return;
        structure.pNext = features.pNext;
        features.pNext = &structure;
    };
    ask(VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME, accelerationStructure);
    ask(VK_KHR_RAY_QUERY_EXTENSION_NAME, rayQuery);
    ask(VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME, rayTracingPipeline);
    vkGetPhysicalDeviceFeatures2(device, &features);
    return {
        .accelerationStructure = accelerationStructure.accelerationStructure == VK_TRUE,
        .rayQuery = rayQuery.rayQuery == VK_TRUE,
        .rayTracingPipeline = rayTracingPipeline.rayTracingPipeline == VK_TRUE,
        .synchronization2 = vulkan13.synchronization2 == VK_TRUE,
        .bufferDeviceAddress = vulkan12.bufferDeviceAddress == VK_TRUE,
    };
}

// The descriptor sets the passes of a phone's frame bind at once (0 to 6 in world/phone/). Vulkan only promises four, and
// binding more than a driver takes ends the game rather than failing.
constexpr uint32_t kRayQueryDescriptorSets = 7;

uint32_t descriptorSetsAtOnce(VkPhysicalDevice device) {
    VkPhysicalDeviceProperties properties{};
    vkGetPhysicalDeviceProperties(device, &properties);
    return properties.limits.maxBoundDescriptorSets;
}

} // namespace

TracingSupport PhysicalDevice::tracingSupport(VkPhysicalDevice device) {
    const TracingFeatures features = tracingFeatures(device, extensionNames(device));
    if (!features.accelerationStructure || !features.synchronization2 || !features.bufferDeviceAddress) {
        return TracingSupport::None;
    }
#ifdef __ANDROID__
    // A phone with ray tracing pipelines too still gets the frame made for phones: the other is far beyond it.
    constexpr bool pipelinesLeftOut = true;
#else
    static const bool pipelinesLeftOut = std::getenv("RADIANTE_NO_RT_PIPELINE") != nullptr;
#endif
    if (features.rayTracingPipeline && !pipelinesLeftOut) return TracingSupport::Pipeline;
    return features.rayQuery && descriptorSetsAtOnce(device) >= kRayQueryDescriptorSets ? TracingSupport::RayQuery :
                                                                                         TracingSupport::None;
}

bool PhysicalDevice::bindsRayQueryFrame(VkPhysicalDevice device) {
    return descriptorSetsAtOnce(device) >= kRayQueryDescriptorSets;
}

bool PhysicalDevice::isRayTracingCapable(VkPhysicalDevice device) {
    return tracingSupport(device) == TracingSupport::Pipeline;
}

void PhysicalDevice::logSupport(VkPhysicalDevice device) {
    const std::unordered_set<std::string> extensions = extensionNames(device);
    const TracingFeatures tracing = tracingFeatures(device, extensions);
    VkPhysicalDeviceVulkan11Features vulkan11{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_1_FEATURES};
    VkPhysicalDeviceVulkan12Features vulkan12{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES, &vulkan11};
    VkPhysicalDeviceFeatures2 core{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2, &vulkan12};
    vkGetPhysicalDeviceFeatures2(device, &core);
    VkPhysicalDeviceProperties properties{};
    vkGetPhysicalDeviceProperties(device, &properties);

    // The errors' stream: it is always kept, and this is read when something is wrong.
    std::ostream &log = radiante::err();
    const auto line = [&](const char *name, bool there) {
        log << "[Support] " << (there ? "yes " : "NO  ") << name << std::endl;
    };
    log << "[Support] " << properties.deviceName << ", Vulkan " << VK_API_VERSION_MAJOR(properties.apiVersion) << "."
        << VK_API_VERSION_MINOR(properties.apiVersion) << "." << VK_API_VERSION_PATCH(properties.apiVersion)
        << ", driver " << properties.driverVersion << std::endl;
    line("acceleration structures", tracing.accelerationStructure);
    line("ray queries", tracing.rayQuery);
    line("ray tracing pipelines", tracing.rayTracingPipeline);
    line("synchronization2", tracing.synchronization2);
    line("seven descriptor sets at once", descriptorSetsAtOnce(device) >= kRayQueryDescriptorSets);
    line("buffer device addresses", tracing.bufferDeviceAddress);
    line("shaderInt64", core.features.shaderInt64 == VK_TRUE);
    line("shaderInt16", core.features.shaderInt16 == VK_TRUE);
    line("shaderFloat64", core.features.shaderFloat64 == VK_TRUE);
    line("shaderFloat16", vulkan12.shaderFloat16 == VK_TRUE);
    line("16 bit storage buffers", vulkan11.storageBuffer16BitAccess == VK_TRUE);
    line("scalar block layout", vulkan12.scalarBlockLayout == VK_TRUE);
    line("runtime descriptor arrays", vulkan12.runtimeDescriptorArray == VK_TRUE);
    line("sampled image array non-uniform indexing", vulkan12.shaderSampledImageArrayNonUniformIndexing == VK_TRUE);
    for (const char *name :
         {VK_KHR_RAY_TRACING_POSITION_FETCH_EXTENSION_NAME, VK_KHR_PUSH_DESCRIPTOR_EXTENSION_NAME,
          VK_KHR_DEFERRED_HOST_OPERATIONS_EXTENSION_NAME, VK_EXT_EXTENDED_DYNAMIC_STATE_2_EXTENSION_NAME,
          VK_EXT_EXTENDED_DYNAMIC_STATE_3_EXTENSION_NAME, VK_EXT_VERTEX_INPUT_DYNAMIC_STATE_EXTENSION_NAME,
          VK_EXT_OPACITY_MICROMAP_EXTENSION_NAME, VK_EXT_MEMORY_BUDGET_EXTENSION_NAME}) {
        line(name, extensions.contains(name));
    }
    // What the renderer builds its bottom-level structures from (chunk_geometry.cpp, entity_geometry.cpp).
    VkFormatProperties format{};
    vkGetPhysicalDeviceFormatProperties(device, VK_FORMAT_R32G32B32_SFLOAT, &format);
    line("float positions in acceleration structures",
         (format.bufferFeatures & VK_FORMAT_FEATURE_ACCELERATION_STRUCTURE_VERTEX_BUFFER_BIT_KHR) != 0);
}

std::unordered_set<std::string> PhysicalDevice::extensionNames(VkPhysicalDevice device) {
    uint32_t count = 0;
    vkEnumerateDeviceExtensionProperties(device, nullptr, &count, nullptr);
    std::vector<VkExtensionProperties> extensions(count);
    vkEnumerateDeviceExtensionProperties(device, nullptr, &count, extensions.data());
    extensions.resize(count);

    std::unordered_set<std::string> names;
    names.reserve(extensions.size());
    for (const VkExtensionProperties &extension : extensions) names.emplace(extension.extensionName);
    return names;
}

} // namespace gpu
