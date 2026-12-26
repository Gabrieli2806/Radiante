// Stands in for NVIDIA's NGX library in a build without DLSS (PRISM_ENABLE_DLSS=OFF), where there is none to link:
// Android. Every call the renderer makes says that the feature is not supported, which is what it hears on any GPU
// without DLSS, so nothing else has to know. The declarations are the SDK's own.
#include "prism/render/modules/world/dlss/dlss_wrapper.hpp"

namespace {

constexpr NVSDK_NGX_Result kAbsent = NVSDK_NGX_Result_FAIL_FeatureNotSupported;

} // namespace

NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_VULKAN_Init(unsigned long long,
                                                  const wchar_t *,
                                                  VkInstance,
                                                  VkPhysicalDevice,
                                                  VkDevice,
                                                  PFN_vkGetInstanceProcAddr,
                                                  PFN_vkGetDeviceProcAddr,
                                                  const NVSDK_NGX_FeatureCommonInfo *,
                                                  NVSDK_NGX_Version) {
    return kAbsent;
}

NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_VULKAN_Shutdown1(VkDevice) {
    return kAbsent;
}

NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_VULKAN_GetCapabilityParameters(NVSDK_NGX_Parameter **parameters) {
    if (parameters != nullptr) *parameters = nullptr;
    return kAbsent;
}

NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_VULKAN_DestroyParameters(NVSDK_NGX_Parameter *) {
    return kAbsent;
}

NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_VULKAN_CreateFeature1(
    VkDevice, VkCommandBuffer, NVSDK_NGX_Feature, NVSDK_NGX_Parameter *, NVSDK_NGX_Handle **handle) {
    if (handle != nullptr) *handle = nullptr;
    return kAbsent;
}

NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_VULKAN_CreateFeature(
    VkCommandBuffer, NVSDK_NGX_Feature, NVSDK_NGX_Parameter *, NVSDK_NGX_Handle **handle) {
    if (handle != nullptr) *handle = nullptr;
    return kAbsent;
}

NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_VULKAN_ReleaseFeature(NVSDK_NGX_Handle *) {
    return kAbsent;
}

NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_VULKAN_EvaluateFeature_C(VkCommandBuffer,
                                                               const NVSDK_NGX_Handle *,
                                                               const NVSDK_NGX_Parameter *,
                                                               PFN_NVSDK_NGX_ProgressCallback_C) {
    return kAbsent;
}

NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_VULKAN_GetFeatureInstanceExtensionRequirements(
    const NVSDK_NGX_FeatureDiscoveryInfo *, uint32_t *count, VkExtensionProperties **extensions) {
    if (count != nullptr) *count = 0;
    if (extensions != nullptr) *extensions = nullptr;
    return kAbsent;
}

NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_VULKAN_GetFeatureDeviceExtensionRequirements(VkInstance,
                                                                                   VkPhysicalDevice,
                                                                                   const NVSDK_NGX_FeatureDiscoveryInfo *,
                                                                                   uint32_t *count,
                                                                                   VkExtensionProperties **extensions) {
    if (count != nullptr) *count = 0;
    if (extensions != nullptr) *extensions = nullptr;
    return kAbsent;
}

// Never reached: no parameters are ever handed out above.
NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_Parameter_GetVoidPointer(NVSDK_NGX_Parameter *, const char *, void **) {
    return kAbsent;
}

void NVSDK_CONV NVSDK_NGX_Parameter_SetUI(NVSDK_NGX_Parameter *, const char *, unsigned int) {}

void NVSDK_CONV NVSDK_NGX_Parameter_SetI(NVSDK_NGX_Parameter *, const char *, int) {}

NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_Parameter_GetUI(NVSDK_NGX_Parameter *, const char *, unsigned int *) {
    return kAbsent;
}

NVSDK_NGX_Result NVSDK_CONV NVSDK_NGX_Parameter_GetF(NVSDK_NGX_Parameter *, const char *, float *) {
    return kAbsent;
}

void NVSDK_CONV NVSDK_NGX_Parameter_SetVoidPointer(NVSDK_NGX_Parameter *, const char *, void *) {}

void NVSDK_CONV NVSDK_NGX_Parameter_SetF(NVSDK_NGX_Parameter *, const char *, float) {}

const wchar_t *NVSDK_CONV GetNGXResultAsString(NVSDK_NGX_Result) {
    return L"this build has no NGX";
}
