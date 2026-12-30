#include "prism/gpu/device.hpp"
#include "prism/render/modules/world/dlss/ngx_answers.hpp"
#include "prism/util/start_timer.hpp"

#include "prism/gpu/diagnostics.hpp"
#include "prism/gpu/display_timing.hpp"
#include "prism/gpu/instance.hpp"
#include "prism/gpu/micromap.hpp"
#include "prism/gpu/physical_device.hpp"
#include "prism/gpu/queue_lock.hpp"
#include "prism/render/framegen/reflex.hpp"
#include "prism/render/modules/world/dlss/dlss_wrapper.hpp"
#include "prism/render/modules/world/xess_upscaler/xess_wrapper.hpp"
#include "prism/util/logging.hpp"

#include <algorithm>
#include <cstddef>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <map>
#include <memory>
#include <span>
#include <string>
#include <string_view>
#include <unordered_set>
#include <vector>

namespace gpu {
namespace {

std::ostream &deviceLog() {
    return radiante::out() << "[Device] ";
}

std::ostream &deviceError() {
    return radiante::err() << "[Device] ";
}

// The switches of each feature structure in a chain, by the structure's type.
using FeatureFlags = std::map<VkStructureType, std::vector<VkBool32>>;

// What createMerged enabled on the device it made last. A wrapper answers for its own device only.
struct CreatedDevice {
    VkDevice handle = VK_NULL_HANDLE;
    TracingSupport tracing = TracingSupport::None;
    bool dlss = false;
    bool dlssFrameGeneration = false;
    bool fsrFrameGeneration = false;
    bool opacityMicromap = false;
    uint32_t opacityMicromapMaxLevel = 0;
    bool rayQuery = false;
    bool enoughDescriptorSets = false;
    bool xess = false;
    bool memoryBudget = false;
    std::unordered_set<std::string> extensions;
    FeatureFlags features;
};

CreatedDevice g_created;

// ---- extensions

// Requested on every device: ray tracing, and what the render modules, upscalers and frame generation build on.
constexpr const char *kRendererExtensions[] = {
    VK_KHR_SWAPCHAIN_EXTENSION_NAME,
    VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME,
    VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME,
    VK_KHR_SPIRV_1_4_EXTENSION_NAME,
    VK_KHR_DEFERRED_HOST_OPERATIONS_EXTENSION_NAME,
    VK_KHR_SYNCHRONIZATION_2_EXTENSION_NAME,
    VK_KHR_PUSH_DESCRIPTOR_EXTENSION_NAME,
    VK_EXT_DESCRIPTOR_INDEXING_EXTENSION_NAME,
    VK_EXT_EXTENDED_DYNAMIC_STATE_2_EXTENSION_NAME,
    VK_EXT_EXTENDED_DYNAMIC_STATE_3_EXTENSION_NAME,
    VK_EXT_VERTEX_INPUT_DYNAMIC_STATE_EXTENSION_NAME,
};

// What FSR frame generation needs from the device.
constexpr const char *kFsrFrameGenerationExtensions[] = {
    VK_KHR_PUSH_DESCRIPTOR_EXTENSION_NAME,
    VK_KHR_SYNCHRONIZATION_2_EXTENSION_NAME,
    VK_KHR_IMAGE_FORMAT_LIST_EXTENSION_NAME,
    VK_EXT_DESCRIPTOR_INDEXING_EXTENSION_NAME,
    VK_EXT_EXTENDED_DYNAMIC_STATE_3_EXTENSION_NAME,
};

// Vulkan 1.2's bufferDeviceAddress feature, which the renderer enables, does what this extension does: an SDK that
// lists it is served without it.
constexpr std::string_view kBufferDeviceAddressExtension = VK_EXT_BUFFER_DEVICE_ADDRESS_EXTENSION_NAME;

// The device extensions an SDK (DLSS, DLSS frame generation, XeSS) asked for. `known` is false when it could not tell;
// that feature is then left off.
struct Requirement {
    bool known = false;
    std::vector<std::string> extensions;
};

// `question` names it among the answers kept from an earlier start (ngx_answers.hpp). A failure is asked again each time.
template <typename Query>
Requirement ngxRequirement(std::string_view question, Query &&query) {
    if (const auto kept = ngx_answers::get(question)) return {.known = true, .extensions = ngx_answers::split(*kept)};
    std::vector<VkExtensionProperties> extensions;
    Requirement requirement;
    requirement.known = NVSDK_NGX_SUCCEED(query(extensions));
    if (requirement.known) {
        for (const VkExtensionProperties &extension : extensions) {
            requirement.extensions.emplace_back(extension.extensionName);
        }
        ngx_answers::put(question, ngx_answers::join(requirement.extensions));
    }
    return requirement;
}

// The extensions the device is made with: Minecraft's own, then the renderer's, each once and in the order first asked
// for. Those the GPU does not offer are reported and left out.
class DeviceExtensions {
  public:
    explicit DeviceExtensions(VkPhysicalDevice physicalDevice)
        : offered_(PhysicalDevice::extensionNames(physicalDevice)) {}

    bool offered(const std::string &name) const {
        return offered_.contains(name);
    }

    // Whether an SDK could tell what it needs and the GPU offers all of it.
    bool serves(const Requirement &requirement) const {
        return requirement.known && std::ranges::all_of(requirement.extensions, [&](const std::string &name) {
                   return name == kBufferDeviceAddressExtension || offered(name);
               });
    }

    void request(const std::string &name) {
        if (requestedNames_.insert(name).second) requested_.push_back(name);
    }

    // An NGX feature's extensions, but for the one the bufferDeviceAddress feature stands in for (a device may not be
    // given both).
    void requestNgx(const Requirement &requirement) {
        for (const std::string &name : requirement.extensions) {
            if (name != kBufferDeviceAddressExtension) request(name);
        }
    }

    // Settles the list. The names point into this object: nothing is requested after.
    std::vector<const char *> enable() {
        std::vector<const char *> names;
        names.reserve(requested_.size());
        for (const std::string &name : requested_) {
            if (!offered(name)) {
                deviceError() << "extension not supported, skipping: " << name << std::endl;
                continue;
            }
            enabled_.insert(name);
            names.push_back(name.c_str());
        }
        return names;
    }

    bool enabled(const std::string &name) const {
        return enabled_.contains(name);
    }

  private:
    std::unordered_set<std::string> offered_;
    std::vector<std::string> requested_;
    std::unordered_set<std::string> requestedNames_;
    std::unordered_set<std::string> enabled_;
};

// ---- features

// The feature structures the renderer fills, chained in a fixed order. The driver fills one with what the GPU supports;
// createMerged fills another with what the device enables. The chain points into the object, so it stays where it is.
struct FeatureChain {
    VkPhysicalDeviceFeatures2 features2{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2};
    VkPhysicalDeviceRayTracingPipelineFeaturesKHR rayTracingPipeline{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_RAY_TRACING_PIPELINE_FEATURES_KHR};
    VkPhysicalDeviceAccelerationStructureFeaturesKHR accelerationStructure{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_ACCELERATION_STRUCTURE_FEATURES_KHR};
    VkPhysicalDeviceVulkan12Features vulkan12{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES};
    VkPhysicalDeviceVulkan11Features vulkan11{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_1_FEATURES};
    VkPhysicalDeviceVulkan13Features vulkan13{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES};
    VkPhysicalDeviceExtendedDynamicState2FeaturesEXT dynamicState2{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_EXTENDED_DYNAMIC_STATE_2_FEATURES_EXT};
    VkPhysicalDeviceExtendedDynamicState3FeaturesEXT dynamicState3{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_EXTENDED_DYNAMIC_STATE_3_FEATURES_EXT};
    VkPhysicalDeviceVertexInputDynamicStateFeaturesEXT vertexInputDynamicState{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VERTEX_INPUT_DYNAMIC_STATE_FEATURES_EXT};
    VkPhysicalDeviceCoherentMemoryFeaturesAMD coherentMemory{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_COHERENT_MEMORY_FEATURES_AMD};
    VkPhysicalDeviceMaintenance5Features maintenance5{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MAINTENANCE_5_FEATURES};
    VkPhysicalDeviceMutableDescriptorTypeFeaturesEXT mutableDescriptorType{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MUTABLE_DESCRIPTOR_TYPE_FEATURES_EXT};
    // The end of the chain, where structures copied from Minecraft's request are added.
    VkBaseOutStructure *tail = nullptr;

    FeatureChain() {
        features2.pNext = &rayTracingPipeline;
        rayTracingPipeline.pNext = &accelerationStructure;
        accelerationStructure.pNext = &vulkan12;
        vulkan12.pNext = &vulkan11;
        vulkan11.pNext = &vulkan13;
        vulkan13.pNext = &dynamicState2;
        dynamicState2.pNext = &dynamicState3;
        dynamicState3.pNext = &vertexInputDynamicState;
        vertexInputDynamicState.pNext = &coherentMemory;
        coherentMemory.pNext = &maintenance5;
        maintenance5.pNext = &mutableDescriptorType;
        mutableDescriptorType.pNext = nullptr;
        tail = reinterpret_cast<VkBaseOutStructure *>(&mutableDescriptorType);
    }

    FeatureChain(const FeatureChain &) = delete;
    FeatureChain &operator=(const FeatureChain &) = delete;

    // Takes a structure out of the chain: one of an extension the device is made without does not belong in its request.
    void drop(void *structure) {
        for (auto *node = reinterpret_cast<VkBaseOutStructure *>(&features2); node != nullptr; node = node->pNext) {
            if (node->pNext != structure) continue;
            node->pNext = node->pNext->pNext;
            if (tail == structure) tail = node;
            return;
        }
    }

    // Leaves only the structures of the extensions given, and the core versions'.
    void dropAllBut(const DeviceExtensions &extensions) {
        const auto keep = [&](const char *extension, void *structure) {
            if (!extensions.enabled(extension)) drop(structure);
        };
        keep(VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME, &rayTracingPipeline);
        keep(VK_KHR_ACCELERATION_STRUCTURE_EXTENSION_NAME, &accelerationStructure);
        keep(VK_EXT_EXTENDED_DYNAMIC_STATE_2_EXTENSION_NAME, &dynamicState2);
        keep(VK_EXT_EXTENDED_DYNAMIC_STATE_3_EXTENSION_NAME, &dynamicState3);
        keep(VK_EXT_VERTEX_INPUT_DYNAMIC_STATE_EXTENSION_NAME, &vertexInputDynamicState);
        keep(VK_AMD_DEVICE_COHERENT_MEMORY_EXTENSION_NAME, &coherentMemory);
        keep(VK_KHR_MAINTENANCE_5_EXTENSION_NAME, &maintenance5);
        keep(VK_EXT_MUTABLE_DESCRIPTOR_TYPE_EXTENSION_NAME, &mutableDescriptorType);
    }

    void append(void *structure) {
        auto *node = static_cast<VkBaseOutStructure *>(structure);
        node->pNext = nullptr;
        tail->pNext = node;
        tail = node;
    }
};

// Reads the switches of the structures FeatureChain is made of, and lists the types of any others in `unknown`. All of
// them are a header and then nothing but VkBool32s.
FeatureFlags flagsOf(const void *chain, std::vector<VkStructureType> &unknown) {
    static const std::map<VkStructureType, size_t> sizes = {
        {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2, sizeof(VkPhysicalDeviceFeatures2)},
        {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_RAY_TRACING_PIPELINE_FEATURES_KHR,
         sizeof(VkPhysicalDeviceRayTracingPipelineFeaturesKHR)},
        {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_ACCELERATION_STRUCTURE_FEATURES_KHR,
         sizeof(VkPhysicalDeviceAccelerationStructureFeaturesKHR)},
        {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_1_FEATURES, sizeof(VkPhysicalDeviceVulkan11Features)},
        {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES, sizeof(VkPhysicalDeviceVulkan12Features)},
        {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES, sizeof(VkPhysicalDeviceVulkan13Features)},
        {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_EXTENDED_DYNAMIC_STATE_2_FEATURES_EXT,
         sizeof(VkPhysicalDeviceExtendedDynamicState2FeaturesEXT)},
        {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_EXTENDED_DYNAMIC_STATE_3_FEATURES_EXT,
         sizeof(VkPhysicalDeviceExtendedDynamicState3FeaturesEXT)},
        {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VERTEX_INPUT_DYNAMIC_STATE_FEATURES_EXT,
         sizeof(VkPhysicalDeviceVertexInputDynamicStateFeaturesEXT)},
        {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_COHERENT_MEMORY_FEATURES_AMD,
         sizeof(VkPhysicalDeviceCoherentMemoryFeaturesAMD)},
        {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MAINTENANCE_5_FEATURES, sizeof(VkPhysicalDeviceMaintenance5Features)},
        {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MUTABLE_DESCRIPTOR_TYPE_FEATURES_EXT,
         sizeof(VkPhysicalDeviceMutableDescriptorTypeFeaturesEXT)},
    };
    constexpr size_t kHeader = offsetof(VkPhysicalDeviceFeatures2, features);
    FeatureFlags flags;
    for (auto *node = static_cast<const VkBaseInStructure *>(chain); node != nullptr; node = node->pNext) {
        const auto size = sizes.find(node->sType);
        if (size == sizes.end()) {
            unknown.push_back(node->sType);
            continue;
        }
        std::vector<VkBool32> &values = flags[node->sType];
        values.resize((size->second - kHeader) / sizeof(VkBool32));
        std::memcpy(values.data(), reinterpret_cast<const char *>(node) + kHeader, values.size() * sizeof(VkBool32));
    }
    return flags;
}

// Takes each listed feature over from what the GPU supports.
template <typename T, typename... Fields>
void enableSupported(T &enabled, const T &supported, Fields... fields) {
    ((enabled.*fields = supported.*fields), ...);
}

// The features the renderer uses, wherever the GPU has them. An extension's features only where it is enabled.
void enableRendererFeatures(FeatureChain &enabled, const FeatureChain &supported, const DeviceExtensions &extensions) {
    using Core = VkPhysicalDeviceFeatures;
    enableSupported(enabled.features2.features, supported.features2.features, &Core::independentBlend,
                    &Core::shaderClipDistance, &Core::shaderCullDistance, &Core::logicOp, &Core::fillModeNonSolid,
                    &Core::depthBiasClamp, &Core::shaderInt64, &Core::shaderFloat64, &Core::shaderInt16,
                    &Core::shaderStorageImageReadWithoutFormat, &Core::shaderStorageImageWriteWithoutFormat);

    using Vulkan11 = VkPhysicalDeviceVulkan11Features;
    enableSupported(enabled.vulkan11, supported.vulkan11, &Vulkan11::storageBuffer16BitAccess);

    using Vulkan12 = VkPhysicalDeviceVulkan12Features;
    enableSupported(
        enabled.vulkan12, supported.vulkan12, &Vulkan12::bufferDeviceAddress,
        &Vulkan12::descriptorBindingUpdateUnusedWhilePending, &Vulkan12::descriptorBindingPartiallyBound,
        &Vulkan12::descriptorIndexing, &Vulkan12::runtimeDescriptorArray,
        &Vulkan12::descriptorBindingVariableDescriptorCount, &Vulkan12::shaderSampledImageArrayNonUniformIndexing,
        &Vulkan12::descriptorBindingUniformBufferUpdateAfterBind,
        &Vulkan12::descriptorBindingSampledImageUpdateAfterBind,
        &Vulkan12::descriptorBindingStorageImageUpdateAfterBind,
        &Vulkan12::descriptorBindingStorageBufferUpdateAfterBind, &Vulkan12::shaderFloat16,
        &Vulkan12::shaderBufferInt64Atomics, &Vulkan12::shaderStorageBufferArrayNonUniformIndexing,
        &Vulkan12::shaderStorageImageArrayNonUniformIndexing, &Vulkan12::shaderUniformBufferArrayNonUniformIndexing);
#ifdef PRISM_ENABLE_XESS
    // What XeSS wants on besides: it may be downloaded while the game runs, and is then used at once (adoptXess).
    enableSupported(enabled.vulkan12, supported.vulkan12, &Vulkan12::shaderInt8, &Vulkan12::scalarBlockLayout);
#endif

    using Vulkan13 = VkPhysicalDeviceVulkan13Features;
    enableSupported(enabled.vulkan13, supported.vulkan13, &Vulkan13::shaderDemoteToHelperInvocation,
                    &Vulkan13::synchronization2);
#ifdef PRISM_ENABLE_XESS
    // For XeSS as well. The dot product is what it asked for here; the subgroup switches are for the GPUs whose matrix
    // units it uses.
    enableSupported(enabled.vulkan13, supported.vulkan13, &Vulkan13::shaderIntegerDotProduct,
                    &Vulkan13::subgroupSizeControl, &Vulkan13::computeFullSubgroups, &Vulkan13::maintenance4);
#endif

    using AccelerationStructure = VkPhysicalDeviceAccelerationStructureFeaturesKHR;
    enableSupported(enabled.accelerationStructure, supported.accelerationStructure,
                    &AccelerationStructure::accelerationStructure,
                    &AccelerationStructure::descriptorBindingAccelerationStructureUpdateAfterBind);
    if (extensions.enabled(VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME)) {
        enableSupported(enabled.rayTracingPipeline, supported.rayTracingPipeline,
                        &VkPhysicalDeviceRayTracingPipelineFeaturesKHR::rayTracingPipeline);
    }

    if (extensions.enabled(VK_EXT_MUTABLE_DESCRIPTOR_TYPE_EXTENSION_NAME)) {
        enableSupported(enabled.mutableDescriptorType, supported.mutableDescriptorType,
                        &VkPhysicalDeviceMutableDescriptorTypeFeaturesEXT::mutableDescriptorType);
    }
    if (extensions.enabled(VK_EXT_EXTENDED_DYNAMIC_STATE_2_EXTENSION_NAME)) {
        using DynamicState2 = VkPhysicalDeviceExtendedDynamicState2FeaturesEXT;
        enableSupported(enabled.dynamicState2, supported.dynamicState2, &DynamicState2::extendedDynamicState2,
                        &DynamicState2::extendedDynamicState2LogicOp);
    }
    if (extensions.enabled(VK_EXT_EXTENDED_DYNAMIC_STATE_3_EXTENSION_NAME)) {
        using DynamicState3 = VkPhysicalDeviceExtendedDynamicState3FeaturesEXT;
        enableSupported(
            enabled.dynamicState3, supported.dynamicState3, &DynamicState3::extendedDynamicState3PolygonMode,
            &DynamicState3::extendedDynamicState3ColorBlendEnable,
            &DynamicState3::extendedDynamicState3ColorBlendEquation,
            &DynamicState3::extendedDynamicState3ColorWriteMask, &DynamicState3::extendedDynamicState3LogicOpEnable);
    }
    if (extensions.enabled(VK_EXT_VERTEX_INPUT_DYNAMIC_STATE_EXTENSION_NAME)) {
        enableSupported(enabled.vertexInputDynamicState, supported.vertexInputDynamicState,
                        &VkPhysicalDeviceVertexInputDynamicStateFeaturesEXT::vertexInputDynamicState);
    }
    if (extensions.enabled(VK_AMD_DEVICE_COHERENT_MEMORY_EXTENSION_NAME)) {
        enableSupported(enabled.coherentMemory, supported.coherentMemory,
                        &VkPhysicalDeviceCoherentMemoryFeaturesAMD::deviceCoherentMemory);
    }
    if (extensions.enabled(VK_KHR_MAINTENANCE_5_EXTENSION_NAME)) {
        enableSupported(enabled.maintenance5, supported.maintenance5,
                        &VkPhysicalDeviceMaintenance5Features::maintenance5);
    }
}

void turnOn(VkBool32 &feature, VkBool32 requested) {
    if (requested != VK_FALSE) feature = VK_TRUE;
}

// Turns on each VkBool32 between byte `begin` and byte `end` of `features` that is on in `requested`.
void turnOnRange(void *features, const void *requested, size_t begin, size_t end) {
    auto *into = static_cast<std::byte *>(features);
    auto *from = static_cast<const std::byte *>(requested);
    for (size_t offset = begin; offset + sizeof(VkBool32) <= end; offset += sizeof(VkBool32)) {
        VkBool32 value;
        std::memcpy(&value, from + offset, sizeof(value));
        if (value == VK_FALSE) continue;
        value = VK_TRUE;
        std::memcpy(into + offset, &value, sizeof(value));
    }
}

void turnOnAll(VkPhysicalDeviceFeatures &features, const VkPhysicalDeviceFeatures &requested) {
    turnOnRange(&features, &requested, 0, sizeof(VkPhysicalDeviceFeatures));
}

// Past their header (sType, pNext), the core feature structures hold nothing but VkBool32 fields.
static_assert(offsetof(VkPhysicalDeviceVulkan11Features, storageBuffer16BitAccess) == sizeof(VkBaseOutStructure));

template <typename T>
    requires requires(T &features) { features.pNext; }
void turnOnAll(T &features, const T &requested) {
    turnOnRange(&features, &requested, sizeof(VkBaseOutStructure), sizeof(T));
}

template <typename T>
const T &as(const VkBaseInStructure *node) {
    return *reinterpret_cast<const T *>(node);
}

// Minecraft's own device request, folded into the renderer's. Its core features turn on the same fields of the
// renderer's structures, the ones in structures that Vulkan 1.2 and 1.3 promoted included (a device may not be given a
// feature in both forms); the extension structures the renderer does not fill are copied to the end of the chain.
class MinecraftFeatures {
  public:
    void merge(const VkDeviceCreateInfo &request, FeatureChain &chain) {
        VkPhysicalDeviceFeatures &core = chain.features2.features;
        if (request.pEnabledFeatures != nullptr) turnOnAll(core, *request.pEnabledFeatures);

        for (auto *node = static_cast<const VkBaseInStructure *>(request.pNext); node != nullptr; node = node->pNext) {
            switch (node->sType) {
                case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2:
                    turnOnAll(core, as<VkPhysicalDeviceFeatures2>(node).features);
                    break;
                case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_1_FEATURES:
                    turnOnAll(chain.vulkan11, as<VkPhysicalDeviceVulkan11Features>(node));
                    break;
                case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES:
                    turnOnAll(chain.vulkan12, as<VkPhysicalDeviceVulkan12Features>(node));
                    break;
                case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES:
                    turnOnAll(chain.vulkan13, as<VkPhysicalDeviceVulkan13Features>(node));
                    break;
                case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SHADER_DRAW_PARAMETERS_FEATURES:
                    turnOn(chain.vulkan11.shaderDrawParameters,
                           as<VkPhysicalDeviceShaderDrawParametersFeatures>(node).shaderDrawParameters);
                    break;
                case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_TIMELINE_SEMAPHORE_FEATURES:
                    turnOn(chain.vulkan12.timelineSemaphore,
                           as<VkPhysicalDeviceTimelineSemaphoreFeatures>(node).timelineSemaphore);
                    break;
                case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_HOST_QUERY_RESET_FEATURES:
                    turnOn(chain.vulkan12.hostQueryReset,
                           as<VkPhysicalDeviceHostQueryResetFeatures>(node).hostQueryReset);
                    break;
                case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SYNCHRONIZATION_2_FEATURES:
                    turnOn(chain.vulkan13.synchronization2,
                           as<VkPhysicalDeviceSynchronization2Features>(node).synchronization2);
                    break;
                case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DYNAMIC_RENDERING_FEATURES:
                    turnOn(chain.vulkan13.dynamicRendering,
                           as<VkPhysicalDeviceDynamicRenderingFeatures>(node).dynamicRendering);
                    break;
                case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VERTEX_ATTRIBUTE_DIVISOR_FEATURES_EXT:
                    copy<VkPhysicalDeviceVertexAttributeDivisorFeaturesEXT>(node, chain);
                    break;
                case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MULTI_DRAW_FEATURES_EXT:
                    copy<VkPhysicalDeviceMultiDrawFeaturesEXT>(node, chain);
                    break;
                default:
                    deviceError() << "unknown feature struct in Minecraft device chain, sType=" << node->sType
                                  << "; skipping" << std::endl;
                    break;
            }
        }
    }

  private:
    template <typename T>
    void copy(const VkBaseInStructure *node, FeatureChain &chain) {
        auto structure = std::make_shared<T>(as<T>(node));
        chain.append(structure.get());
        copies_.push_back(std::move(structure));
    }

    std::vector<std::shared_ptr<void>> copies_;
};

// ---- pipeline cache file

// Where the pipeline cache is kept. Set by the mod at start-up, read by the thread that builds the first pipeline.
struct PipelineCacheFile {
    std::mutex mutex;
    std::filesystem::path path;
};

PipelineCacheFile &pipelineCacheFile() {
    static PipelineCacheFile file;
    return file;
}

std::filesystem::path pipelineCachePath() {
    PipelineCacheFile &file = pipelineCacheFile();
    std::lock_guard<std::mutex> lock(file.mutex);
    return file.path;
}

std::vector<char> readFile(const std::filesystem::path &file) {
    std::ifstream in(file, std::ios::binary | std::ios::ate);
    if (!in) return {};
    const std::streamsize size = in.tellg();
    if (size <= 0) return {};
    std::vector<char> data(static_cast<size_t>(size));
    in.seekg(0);
    if (!in.read(data.data(), size)) return {};
    return data;
}

// Writes through a temporary file beside the target and moves it over, so a crash mid-write leaves the old file whole.
void replaceFile(const std::filesystem::path &file, std::span<const char> data) {
    std::error_code error;
    std::filesystem::create_directories(file.parent_path(), error);
    std::filesystem::path temporary = file;
    temporary += ".tmp";
    {
        std::ofstream out(temporary, std::ios::binary | std::ios::trunc);
        out.write(data.data(), static_cast<std::streamsize>(data.size()));
        out.close();
        if (out.fail()) {
            std::filesystem::remove(temporary, error);
            return;
        }
    }
    std::filesystem::rename(temporary, file, error);
    if (error) std::filesystem::remove(temporary, error);
}

// The pipeline cache file ends with this mark, the size of the driver's data before it and a hash of that data. The
// driver checks only part of what it is handed, and a damaged file (a disk, an antivirus, a copy cut short) could
// crash it; one that fails the check starts the cache empty, which costs a compile and nothing more. A file without
// the footer, as written before it existed, is taken as it is: refusing it would make every player compile again.
constexpr uint64_t kCacheFooterMark = 0x31454843544E4452ull; // "RDNTCHE1"

// The name of the pipeline cache file before it had the footer.
constexpr const char *kOldPipelineCacheName = "pipeline_cache.bin";

uint64_t hashBytes(std::span<const char> data) {
    uint64_t hash = 14695981039346656037ull;
    for (char byte : data) {
        hash ^= static_cast<unsigned char>(byte);
        hash *= 1099511628211ull;
    }
    return hash;
}

// Drops the footer of the file's data; false when it is there and does not match (the data is then left empty).
bool takeCacheFooter(std::vector<char> &data) {
    constexpr size_t footer = 3 * sizeof(uint64_t);
    if (data.size() < footer) return true;
    uint64_t mark = 0, size = 0, hash = 0;
    std::memcpy(&mark, data.data() + data.size() - sizeof(uint64_t), sizeof(uint64_t));
    if (mark != kCacheFooterMark) return true;
    std::memcpy(&size, data.data() + data.size() - footer, sizeof(uint64_t));
    std::memcpy(&hash, data.data() + data.size() - 2 * sizeof(uint64_t), sizeof(uint64_t));
    if (size != data.size() - footer || hashBytes(std::span<const char>(data.data(), size)) != hash) {
        data.clear();
        return false;
    }
    data.resize(size);
    return true;
}

// Whether cache data was written by this GPU and driver. The driver would start empty on data from another one anyway;
// checking first also keeps a file with a damaged header from reaching it.
bool cacheDataFits(std::span<const char> data, const VkPhysicalDeviceProperties &properties) {
    VkPipelineCacheHeaderVersionOne header{};
    if (data.size() < sizeof(header)) return false;
    std::memcpy(&header, data.data(), sizeof(header));
    return header.headerSize >= sizeof(header) && header.headerVersion == VK_PIPELINE_CACHE_HEADER_VERSION_ONE &&
           header.vendorID == properties.vendorID && header.deviceID == properties.deviceID &&
           std::memcmp(header.pipelineCacheUUID, properties.pipelineCacheUUID, VK_UUID_SIZE) == 0;
}

// Whether DLSS frame generation can run on this GPU: an NVIDIA GPU from Ada on. NVIDIA's PCI device ids grow with
// each generation and Ada's start at 0x2680 (Turing and Ampere, and the data centre parts of their time, lie below).
// An unknown vendor or a newer id is left to NGX's own answer.
bool mayRunDlssFrameGeneration(VkPhysicalDevice physicalDevice) {
    if (std::getenv("RADIANTE_NO_DLSS_FG") != nullptr) return false;
    VkPhysicalDeviceProperties properties{};
    vkGetPhysicalDeviceProperties(physicalDevice, &properties);
    constexpr uint32_t kNvidia = 0x10DE;
    constexpr uint32_t kFirstAdaDeviceId = 0x2680;
    return properties.vendorID != kNvidia || properties.deviceID >= kFirstAdaDeviceId;
}

} // namespace

#ifdef __ANDROID__
// The device as Minecraft asked for it, with nothing of the renderer's: the game runs without ray tracing.
static VkResult createAsAsked(VkPhysicalDevice physicalDevice,
                              const VkDeviceCreateInfo &request,
                              const VkAllocationCallbacks *allocator,
                              VkDevice *outDevice) {
    const VkResult result = vkCreateDevice(physicalDevice, &request, allocator, outDevice);
    deviceError() << "made the device as Minecraft asked, without ray tracing: result " << result << std::endl;
    g_created = {};
    if (result == VK_SUCCESS) volkLoadDevice(*outDevice);
    return result;
}
#endif

// ---- creation

VkResult Device::createMerged(VkPhysicalDevice physicalDeviceHandle,
                              const VkDeviceCreateInfo *baseInfo,
                              const VkAllocationCallbacks *allocator,
                              VkDevice *outDevice) {
    if (baseInfo == nullptr || outDevice == nullptr) return VK_ERROR_INITIALIZATION_FAILED;

    const prism::StartTimer timer("device, all of it");
    // The upscaler SDKs are asked through the renderer's wrappers.
    auto instance = Instance::create(Instance::lastCreatedInstance());
    auto physicalDevice = PhysicalDevice::create(instance, physicalDeviceHandle, 0, 0);

    const TracingSupport tracing = [&] {
        const prism::StartTimer capableTimer("ray tracing capable");
        return PhysicalDevice::tracingSupport(physicalDeviceHandle);
    }();
    if (tracing != TracingSupport::Pipeline) PhysicalDevice::logSupport(physicalDeviceHandle);
    if (tracing == TracingSupport::None) {
        deviceError() << "selected GPU does not support hardware ray tracing" << std::endl;
#ifdef __ANDROID__
        return createAsAsked(physicalDeviceHandle, *baseInfo, allocator, outDevice);
#else
        return VK_ERROR_FEATURE_NOT_PRESENT;
#endif
    }

    ngx_answers::open(physicalDeviceHandle);
    DeviceExtensions extensions(physicalDeviceHandle);
    for (uint32_t i = 0; i < baseInfo->enabledExtensionCount; i++) {
        extensions.request(baseInfo->ppEnabledExtensionNames[i]);
    }
    for (const char *name : kRendererExtensions) {
        if (tracing == TracingSupport::RayQuery &&
            std::string_view(name) == VK_KHR_RAY_TRACING_PIPELINE_EXTENSION_NAME) {
            continue;
        }
        extensions.request(name);
    }

    // NVIDIA Reflex (VK_NV_low_latency2; the present ids tie its markers to presented frames).
    const bool reflexSupported = [&] {
        const prism::StartTimer reflexTimer("Reflex support");
        return tracing != TracingSupport::RayQuery && framegen::Reflex::deviceSupports(physicalDeviceHandle);
    }();
    if (reflexSupported) {
        extensions.request(VK_NV_LOW_LATENCY_2_EXTENSION_NAME);
        extensions.request(VK_KHR_PRESENT_ID_EXTENSION_NAME);
    }

    // DLSS frame generation, driven through NGX directly. Only asked of a GPU that can run it: before Ada there is
    // nothing for it to find. RADIANTE_NO_DLSS_FG skips it on any GPU.
    // Left unasked, the requirement stays unknown and frame generation is reported as unavailable.
    Requirement dlssFrameGeneration;
    if (mayRunDlssFrameGeneration(physicalDeviceHandle)) {
        const prism::StartTimer frameGenerationTimer("DLSS frame generation's device extensions");
        dlssFrameGeneration = ngxRequirement("frame_generation_extensions", [&](std::vector<VkExtensionProperties> &list) {
            return NgxContext::getDlssFrameGenerationRequiredDeviceExtensions(instance, physicalDevice, list);
        });
        extensions.requestNgx(dlssFrameGeneration);
    } else {
        deviceLog() << "dlss frame generation not asked for: this GPU cannot run it, or RADIANTE_NO_DLSS_FG is set"
                    << std::endl;
    }
    // The one extension FSR frame generation needs that the renderer does not request anyway.
    extensions.request(VK_KHR_IMAGE_FORMAT_LIST_EXTENSION_NAME);

    const Requirement dlss = ngxRequirement("dlss_extensions", [&](std::vector<VkExtensionProperties> &list) {
        return NgxContext::getDlssRRRequiredDeviceExtensions(instance, physicalDevice, list);
    });
    if (!dlss.known) deviceLog() << "dlss device extensions unavailable; skipping." << std::endl;
    extensions.requestNgx(dlss);

    // Every extension XeSS lists is requested, VK_EXT_buffer_device_address included.
    Requirement xess;
#ifdef PRISM_ENABLE_XESS
    std::vector<const char *> xessExtensions;
    const bool xessAsked = [&] {
        const prism::StartTimer xessTimer("XeSS device extensions");
        return prism::XeSSWrapper::getRequiredDeviceExtensions(instance->vkInstance(), physicalDeviceHandle, xessExtensions);
    }();
    if (xessAsked) {
        xess.known = true;
        xess.extensions.assign(xessExtensions.begin(), xessExtensions.end());
    } else {
        deviceLog() << "xess device extensions unavailable; skipping." << std::endl;
    }
#endif
    for (const std::string &name : xess.extensions) extensions.request(name);
#ifdef PRISM_ENABLE_XESS
    // Its libraries may come while the game runs (adoptXess): the one extension it lists that is not asked for anyway.
    if (extensions.offered(VK_EXT_MUTABLE_DESCRIPTOR_TYPE_EXTENSION_NAME)) {
        extensions.request(VK_EXT_MUTABLE_DESCRIPTOR_TYPE_EXTENSION_NAME);
    }
#endif

    if (extensions.offered(VK_AMD_DEVICE_COHERENT_MEMORY_EXTENSION_NAME)) {
        extensions.request(VK_AMD_DEVICE_COHERENT_MEMORY_EXTENSION_NAME);
    }
    // Opacity micromaps: cut-out terrain (leaves, grass, flowers) is baked into per-texel opacity, so most rays that
    // meet it are answered by the traversal hardware without running the any-hit shader. Optional: without them the
    // any-hit shader decides every such hit, as before. RADIANTE_NO_OMM leaves them off, to compare the two.
    const bool micromapWanted = std::getenv("RADIANTE_NO_OMM") == nullptr;
    const bool micromapOffered = extensions.offered(VK_EXT_OPACITY_MICROMAP_EXTENSION_NAME);
    if (micromapWanted && micromapOffered) extensions.request(VK_EXT_OPACITY_MICROMAP_EXTENSION_NAME);
    // Ray queries: shadow rays that only ask whether something is in the way, traced inline in the shader that
    // asks instead of through the shadow hit group.
    if (extensions.offered(VK_KHR_RAY_QUERY_EXTENSION_NAME)) extensions.request(VK_KHR_RAY_QUERY_EXTENSION_NAME);
    // Android shows a frame at the moment it is told, instead of at the first refresh after it is done.
    if (extensions.offered(VK_GOOGLE_DISPLAY_TIMING_EXTENSION_NAME)) {
        extensions.request(VK_GOOGLE_DISPLAY_TIMING_EXTENSION_NAME);
    }
    // The driver's own budget of video memory for the game, other programs' use taken off; without it the allocator
    // takes four fifths of the card's memory, and Automatic Texture Detail could not tell a card shared with a
    // browser and a video from an idle one.
    if (extensions.offered(VK_EXT_MEMORY_BUDGET_EXTENSION_NAME)) extensions.request(VK_EXT_MEMORY_BUDGET_EXTENSION_NAME);
    if (diagnostics::pipelineStatsRequested() && extensions.offered(VK_KHR_PIPELINE_EXECUTABLE_PROPERTIES_EXTENSION_NAME)) {
        extensions.request(VK_KHR_PIPELINE_EXECUTABLE_PROPERTIES_EXTENSION_NAME);
    }
    // Nsight Aftermath crash dumps (RADIANTE_AFTERMATH, development only): the driver's diagnostics configuration
    // makes it keep shader debug information and track resources, which the dump of a lost device then carries.
    const bool aftermath = diagnostics::enableAftermath() &&
                           extensions.offered(VK_NV_DEVICE_DIAGNOSTICS_CONFIG_EXTENSION_NAME);
    if (aftermath) extensions.request(VK_NV_DEVICE_DIAGNOSTICS_CONFIG_EXTENSION_NAME);
    if ((aftermath || diagnostics::checkpointsRequested()) &&
        extensions.offered(VK_NV_DEVICE_DIAGNOSTIC_CHECKPOINTS_EXTENSION_NAME)) {
        extensions.request(VK_NV_DEVICE_DIAGNOSTIC_CHECKPOINTS_EXTENSION_NAME);
    }

    const std::vector<const char *> enabledExtensions = extensions.enable();
    const bool dlssCompatible = instance->isDlssInstanceExtensionsCompatible() && extensions.serves(dlss);
    const bool dlssFrameGenerationCompatible =
        instance->isDlssFrameGenerationInstanceExtensionsCompatible() && extensions.serves(dlssFrameGeneration);
    const bool fsrFrameGenerationCompatible =
        std::ranges::all_of(kFsrFrameGenerationExtensions, [&](const char *name) { return extensions.enabled(name); });
    bool xessCompatible = instance->isXessInstanceExtensionsCompatible() && extensions.serves(xess);

    FeatureChain supported;
    vkGetPhysicalDeviceFeatures2(physicalDeviceHandle, &supported.features2);

    FeatureChain enabled;
    enabled.dropAllBut(extensions);
    enableRendererFeatures(enabled, supported, extensions);

    MinecraftFeatures minecraft;
    minecraft.merge(*baseInfo, enabled);

#ifdef PRISM_ENABLE_XESS
    if (xessCompatible) {
        // XeSS turns on what it needs in the chain.
        void *chain = &enabled.features2;
        if (!prism::XeSSWrapper::getRequiredDeviceFeatures(instance->vkInstance(), physicalDeviceHandle, &chain)) {
            xessCompatible = false;
            deviceLog() << "xess device feature requirements are not fully satisfied." << std::endl;
        }
    }
#endif

    // Reflex ties its latency markers to presented frames by present id.
    VkPhysicalDevicePresentIdFeaturesKHR presentId{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PRESENT_ID_FEATURES_KHR};
    bool reflexEnabled = false;
    if (extensions.enabled(VK_NV_LOW_LATENCY_2_EXTENSION_NAME) &&
        extensions.enabled(VK_KHR_PRESENT_ID_EXTENSION_NAME)) {
        VkPhysicalDevicePresentIdFeaturesKHR supportedPresentId{
            VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PRESENT_ID_FEATURES_KHR};
        VkPhysicalDeviceFeatures2 query{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2, &supportedPresentId};
        vkGetPhysicalDeviceFeatures2(physicalDeviceHandle, &query);
        reflexEnabled = supportedPresentId.presentId == VK_TRUE;
        if (reflexEnabled) {
            presentId.presentId = VK_TRUE;
            presentId.pNext = enabled.features2.pNext;
            enabled.features2.pNext = &presentId;
        }
    }

    VkPhysicalDeviceOpacityMicromapFeaturesEXT micromap{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_OPACITY_MICROMAP_FEATURES_EXT};
    bool micromapEnabled = false;
    uint32_t micromapMaxLevel = 0;
    if (extensions.enabled(VK_EXT_OPACITY_MICROMAP_EXTENSION_NAME)) {
        VkPhysicalDeviceOpacityMicromapFeaturesEXT supportedMicromap{
            VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_OPACITY_MICROMAP_FEATURES_EXT};
        VkPhysicalDeviceFeatures2 query{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2, &supportedMicromap};
        vkGetPhysicalDeviceFeatures2(physicalDeviceHandle, &query);
        VkPhysicalDeviceOpacityMicromapPropertiesEXT micromapProperties{
            VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_OPACITY_MICROMAP_PROPERTIES_EXT};
        VkPhysicalDeviceProperties2 properties{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2, &micromapProperties};
        vkGetPhysicalDeviceProperties2(physicalDeviceHandle, &properties);
        micromapMaxLevel = std::min(micromapProperties.maxOpacity2StateSubdivisionLevel,
                                    micromapProperties.maxOpacity4StateSubdivisionLevel);
        micromapEnabled = supportedMicromap.micromap == VK_TRUE;
        if (micromapEnabled) {
            micromap.micromap = VK_TRUE;
            micromap.pNext = enabled.features2.pNext;
            enabled.features2.pNext = &micromap;
        }
    }

    VkPhysicalDeviceRayQueryFeaturesKHR rayQuery{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_RAY_QUERY_FEATURES_KHR};
    bool rayQueryEnabled = false;
    if (extensions.enabled(VK_KHR_RAY_QUERY_EXTENSION_NAME)) {
        VkPhysicalDeviceRayQueryFeaturesKHR supportedRayQuery{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_RAY_QUERY_FEATURES_KHR};
        VkPhysicalDeviceFeatures2 query{VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2, &supportedRayQuery};
        vkGetPhysicalDeviceFeatures2(physicalDeviceHandle, &query);
        rayQueryEnabled = supportedRayQuery.rayQuery == VK_TRUE;
        if (rayQueryEnabled) {
            rayQuery.rayQuery = VK_TRUE;
            rayQuery.pNext = enabled.features2.pNext;
            enabled.features2.pNext = &rayQuery;
        }
    }

    VkPhysicalDevicePipelineExecutablePropertiesFeaturesKHR pipelineStats{
        VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PIPELINE_EXECUTABLE_PROPERTIES_FEATURES_KHR};
    const bool pipelineStatsEnabled = extensions.enabled(VK_KHR_PIPELINE_EXECUTABLE_PROPERTIES_EXTENSION_NAME);
    if (pipelineStatsEnabled) {
        pipelineStats.pipelineExecutableInfo = VK_TRUE;
        pipelineStats.pNext = enabled.features2.pNext;
        enabled.features2.pNext = &pipelineStats;
    }

    // Kept for an upscaler that comes later (adoptXess). Structures of Minecraft's own are of no use to it.
    std::vector<VkStructureType> othersEnabled;
    FeatureFlags enabledFlags = flagsOf(&enabled.features2, othersEnabled);

    // Minecraft's queues, layers and flags as it asked for them.
    VkDeviceCreateInfo createInfo = *baseInfo;
    createInfo.pNext = &enabled.features2;
    VkDeviceDiagnosticsConfigCreateInfoNV aftermathConfig{VK_STRUCTURE_TYPE_DEVICE_DIAGNOSTICS_CONFIG_CREATE_INFO_NV};
    if (extensions.enabled(VK_NV_DEVICE_DIAGNOSTICS_CONFIG_EXTENSION_NAME)) {
        aftermathConfig.flags = VK_DEVICE_DIAGNOSTICS_CONFIG_ENABLE_AUTOMATIC_CHECKPOINTS_BIT_NV |
                                VK_DEVICE_DIAGNOSTICS_CONFIG_ENABLE_RESOURCE_TRACKING_BIT_NV |
                                VK_DEVICE_DIAGNOSTICS_CONFIG_ENABLE_SHADER_DEBUG_INFO_BIT_NV |
                                VK_DEVICE_DIAGNOSTICS_CONFIG_ENABLE_SHADER_ERROR_REPORTING_BIT_NV;
        aftermathConfig.pNext = createInfo.pNext;
        createInfo.pNext = &aftermathConfig;
    }
    createInfo.pEnabledFeatures = nullptr;
    createInfo.enabledExtensionCount = static_cast<uint32_t>(enabledExtensions.size());
    createInfo.ppEnabledExtensionNames = enabledExtensions.data();

    const VkResult result = [&] {
        const prism::StartTimer timer("vkCreateDevice");
        return vkCreateDevice(physicalDeviceHandle, &createInfo, allocator, outDevice);
    }();
    if (result != VK_SUCCESS) {
        deviceError() << "vkCreateDevice failed: " << result << std::endl;
#ifdef __ANDROID__
        return createAsAsked(physicalDeviceHandle, *baseInfo, allocator, outDevice);
#else
        return result;
#endif
    }

    volkLoadDevice(*outDevice);
    framegen::Reflex::setDevice(*outDevice, reflexEnabled);
    DisplayTiming::setEnabled(extensions.enabled(VK_GOOGLE_DISPLAY_TIMING_EXTENSION_NAME));
    installQueueLockHooks();
    diagnostics::setCheckpointsEnabled(extensions.enabled(VK_NV_DEVICE_DIAGNOSTIC_CHECKPOINTS_EXTENSION_NAME));
    diagnostics::setPipelineStatsEnabled(pipelineStatsEnabled);

    g_created = {
        .handle = *outDevice,
        .tracing = tracing,
        .dlss = dlssCompatible,
        .dlssFrameGeneration = dlssFrameGenerationCompatible,
        .fsrFrameGeneration = fsrFrameGenerationCompatible,
        .opacityMicromap = micromapEnabled,
        .opacityMicromapMaxLevel = micromapMaxLevel,
        .rayQuery = rayQueryEnabled,
        .enoughDescriptorSets = PhysicalDevice::bindsRayQueryFrame(physicalDeviceHandle),
        .xess = xessCompatible,
        .memoryBudget = extensions.enabled(VK_EXT_MEMORY_BUDGET_EXTENSION_NAME),
        .extensions = {enabledExtensions.begin(), enabledExtensions.end()},
        .features = std::move(enabledFlags),
    };
    deviceLog() << "created shared device with " << enabledExtensions.size() << " extensions (dlss=" << dlssCompatible
                << ", dlss frame generation=" << dlssFrameGenerationCompatible
                << ", fsr frame generation=" << fsrFrameGenerationCompatible
                << ", opacity micromaps=" << micromapEnabled
                << (micromapOffered ? (micromapWanted ? "" : " (turned off by RADIANTE_NO_OMM)") : " (not offered)")
                << ", xess=" << xessCompatible << ")" << std::endl;
    return VK_SUCCESS;
}

bool Device::servesRenderer(VkDevice device) {
    return device != VK_NULL_HANDLE && g_created.handle == device;
}

TracingSupport Device::tracing() {
    return g_created.tracing;
}

bool Device::mobile() {
    return g_created.tracing == TracingSupport::RayQuery;
}

bool Device::fluxCapable() {
    return g_created.rayQuery && g_created.enoughDescriptorSets;
}

VkPipelineStageFlags2 Device::tracingStages() {
    return VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT |
           (g_created.tracing == TracingSupport::Pipeline ? VK_PIPELINE_STAGE_2_RAY_TRACING_SHADER_BIT_KHR :
                                                            VkPipelineStageFlags2{0});
}

VkPipelineStageFlags2 Device::stagesHere(VkPipelineStageFlags2 stages) {
    constexpr VkPipelineStageFlags2 kTracing = VK_PIPELINE_STAGE_2_RAY_TRACING_SHADER_BIT_KHR;
    if ((stages & kTracing) == 0) return stages;
    if (g_created.tracing != TracingSupport::Pipeline) stages &= ~kTracing;
    return stages | VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT;
}

VkShaderStageFlags Device::shaderStagesHere(VkShaderStageFlags stages) {
    constexpr VkShaderStageFlags kTracing = VK_SHADER_STAGE_RAYGEN_BIT_KHR | VK_SHADER_STAGE_MISS_BIT_KHR |
                                            VK_SHADER_STAGE_CLOSEST_HIT_BIT_KHR | VK_SHADER_STAGE_ANY_HIT_BIT_KHR |
                                            VK_SHADER_STAGE_INTERSECTION_BIT_KHR | VK_SHADER_STAGE_CALLABLE_BIT_KHR;
    if ((stages & kTracing) == 0) return stages;
    if (g_created.tracing != TracingSupport::Pipeline) stages &= ~kTracing;
    return stages | VK_SHADER_STAGE_COMPUTE_BIT;
}

// ---- Device

Device::Device(std::shared_ptr<Instance> instance,
               std::shared_ptr<PhysicalDevice> physicalDevice,
               VkDevice device,
               VkQueue mainQueue,
               VkQueue secondaryQueue)
    : instance_(std::move(instance)),
      physicalDevice_(std::move(physicalDevice)),
      device_(device),
      mainQueue_(mainQueue),
      secondaryQueue_(secondaryQueue) {
    // createMerged loaded the device it made already. Loading it again would drop the queue lock hooks until they are
    // installed again, while other threads may be submitting.
    if (volkGetLoadedDevice() != device_) volkLoadDevice(device_);
    installQueueLockHooks();
    setOpacityMicromapsEnabled(isOpacityMicromapEnabled());
}

Device::~Device() {
    // The device is Minecraft's; only the pipeline cache is the renderer's.
    savePipelineCache();
    if (pipelineCache_ != VK_NULL_HANDLE) vkDestroyPipelineCache(device_, pipelineCache_, nullptr);
}

VkDevice &Device::vkDevice() {
    return device_;
}

VkQueue &Device::mainVkQueue() {
    return mainQueue_;
}

VkQueue &Device::secondaryQueue() {
    return secondaryQueue_;
}

bool Device::isDlssDeviceExtensionsCompatible() const {
    return g_created.handle == device_ && g_created.dlss;
}

bool Device::isXessDeviceExtensionsCompatible() const {
    return g_created.handle == device_ && g_created.xess;
}

bool Device::adoptXess() {
#ifdef PRISM_ENABLE_XESS
    if (g_created.handle != device_) return false;
    if (g_created.xess) return true;
    if (!instance_->adoptXess()) return false;

    std::vector<const char *> needed;
    if (!prism::XeSSWrapper::getRequiredDeviceExtensions(instance_->vkInstance(), physicalDevice_->vkPhysicalDevice(),
                                                         needed)) {
        return false;
    }
    bool met = true;
    for (const char *name : needed) {
        if (name != kBufferDeviceAddressExtension && !g_created.extensions.contains(name)) {
            deviceLog() << "xess needs " << name << ", which the device was made without" << std::endl;
            met = false;
        }
    }

    // XeSS turns on what it needs in a chain where nothing is on: each of those has to be on already.
    FeatureChain wanted;
    void *chain = &wanted.features2;
    if (!prism::XeSSWrapper::getRequiredDeviceFeatures(instance_->vkInstance(), physicalDevice_->vkPhysicalDevice(),
                                                       &chain)) {
        return false;
    }
    std::vector<VkStructureType> unknown;
    for (const auto &[type, flags] : flagsOf(chain, unknown)) {
        const auto enabled = g_created.features.find(type);
        for (size_t i = 0; i < flags.size(); i++) {
            if (flags[i] == VK_FALSE) continue;
            if (enabled == g_created.features.end() || enabled->second[i] == VK_FALSE) {
                deviceLog() << "xess needs switch " << i << " of feature structure " << type
                            << ", which the device was made without" << std::endl;
                met = false;
            }
        }
    }
    for (const VkStructureType type : unknown) {
        deviceLog() << "xess needs feature structure " << type << ", which the device was made without" << std::endl;
        met = false;
    }
    if (!met) return false;
    g_created.xess = true;
    return true;
#else
    return false;
#endif
}

bool Device::isDlssFrameGenerationDeviceExtensionsCompatible() const {
    return g_created.handle == device_ && g_created.dlssFrameGeneration;
}

bool Device::isFsrFrameGenerationDeviceExtensionsCompatible() const {
    return g_created.handle == device_ && g_created.fsrFrameGeneration;
}

bool Device::isRayQueryEnabled() const {
    return g_created.handle == device_ && g_created.rayQuery;
}

bool Device::isOpacityMicromapEnabled() const {
    return g_created.handle == device_ && g_created.opacityMicromap;
}

bool Device::isMemoryBudgetEnabled() const {
    return g_created.handle == device_ && g_created.memoryBudget;
}

uint32_t Device::opacityMicromapMaxSubdivisionLevel() const {
    return isOpacityMicromapEnabled() ? g_created.opacityMicromapMaxLevel : 0;
}

// ---- pipeline cache

void Device::setPipelineCacheFile(const std::filesystem::path &file) {
    PipelineCacheFile &setting = pipelineCacheFile();
    std::lock_guard<std::mutex> lock(setting.mutex);
    setting.path = file;
}

VkPipelineCache Device::pipelineCache() {
    std::lock_guard<std::mutex> lock(pipelineCacheMutex_);
    if (pipelineCacheAttempted_) return pipelineCache_;
    pipelineCacheAttempted_ = true;

    const std::filesystem::path file = pipelineCachePath();
    std::vector<char> data = file.empty() ? std::vector<char>() : readFile(file);
    // The first start after the footer was added reads the file versions before it wrote (kOldPipelineCacheName),
    // which is left as it was: an older Radiante started on the same folder still reads it, and handed the new file
    // with its footer the driver failed every pipeline.
    if (data.empty() && !file.empty()) data = readFile(file.parent_path() / kOldPipelineCacheName);
    if (!takeCacheFooter(data)) {
        deviceLog() << "pipeline cache file is damaged; starting empty" << std::endl;
    }
    if (!data.empty() && physicalDevice_ != nullptr && !cacheDataFits(data, physicalDevice_->properties())) {
        deviceLog() << "pipeline cache file does not match this GPU and driver; starting empty" << std::endl;
        data.clear();
    }

    VkPipelineCacheCreateInfo info{VK_STRUCTURE_TYPE_PIPELINE_CACHE_CREATE_INFO};
    info.initialDataSize = data.size();
    info.pInitialData = data.empty() ? nullptr : data.data();
    VkResult result = vkCreatePipelineCache(device_, &info, nullptr, &pipelineCache_);
    if (result != VK_SUCCESS && !data.empty()) {
        // Data the driver will not take (a damaged file): start empty.
        data.clear();
        info.initialDataSize = 0;
        info.pInitialData = nullptr;
        result = vkCreatePipelineCache(device_, &info, nullptr, &pipelineCache_);
    }
    if (result != VK_SUCCESS) {
        pipelineCache_ = VK_NULL_HANDLE;
        deviceError() << "cannot create the pipeline cache (" << result << "); pipelines are built without one"
                      << std::endl;
    } else {
        deviceLog() << "pipeline cache loaded: " << data.size() / 1024 << " KiB" << std::endl;
    }
    return pipelineCache_;
}

void Device::savePipelineCache() {
    std::lock_guard<std::mutex> saving(pipelineCacheSaveMutex_);
    VkPipelineCache cache;
    {
        std::lock_guard<std::mutex> lock(pipelineCacheMutex_);
        cache = pipelineCache_;
    }
    const std::filesystem::path file = pipelineCachePath();
    if (cache == VK_NULL_HANDLE || file.empty()) return;

    size_t size = 0;
    if (vkGetPipelineCacheData(device_, cache, &size, nullptr) != VK_SUCCESS || size == 0) return;
    std::vector<char> data(size);
    if (vkGetPipelineCacheData(device_, cache, &size, data.data()) != VK_SUCCESS) return;
    data.resize(size);
    const uint64_t footer[3] = {static_cast<uint64_t>(size), hashBytes(data), kCacheFooterMark};
    data.insert(data.end(), reinterpret_cast<const char *>(footer), reinterpret_cast<const char *>(footer) + sizeof(footer));
    replaceFile(file, data);
    deviceLog() << "pipeline cache saved: " << size / 1024 << " KiB" << std::endl;
}

} // namespace gpu
