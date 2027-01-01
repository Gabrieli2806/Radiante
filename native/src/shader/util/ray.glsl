#ifndef RAY_GLSL
#define RAY_GLSL

// Path state helpers: the bit layout of MainRay.stateBits with a getter and setter per flag, and the albedo decode of
// everything that reads a texture's colour.

#include "util/ray_payloads.glsl"

// Where the device has opacity micromaps (VPT_OMM_SUPPORTED), rays read those of cut-out terrain in two states: alpha is
// tested at the texture's full resolution, and each micro-triangle the micromap leaves unknown is marked opaque or
// transparent by exactly that test (render/opacity_micromaps.hpp), so a ray needs no test of its own there. The flag is
// gl_RayFlagsForceOpacityMicromap2StateEXT given by its value: the renderer declares its capability in the compiled module
// itself (gpu/shader.cpp, declareOpacityMicromaps), as enabling GL_EXT_opacity_micromap here crippled the SPIR-V optimizer.
#if defined(VPT_OMM_SUPPORTED) && VPT_OMM_SUPPORTED != 0
#    define VPT_OMM_2STATE_FLAG 0x400u
#else
#    define VPT_OMM_2STATE_FLAG 0u
#endif

// ---- stateBits layout ----------------------------------------------------------------------------------------
// bits 0-7    bounce count
// the rest    one flag each, described where declared
const uint rayBounceMask = 0xFFu;
// The ray is still the camera's own: up to now it has only gone through see-through surfaces (clear glass, sheets
// of water). The far face of a glass block, or the second side of a pane, is then looked through like the first
// rather than shaded as a mirror that would reflect the outside back at the viewer.
const uint rayCameraPathBit = 1u << 23u;
// Since it last scattered off a surface, the ray has gone into a vanilla cloud: the sun and moon
// behind it are hidden, not shown through its haze. Cleared when the ray leaves a surface it did not just pass through.
const uint rayCrossedCloudBit = 1u << 29u;
// How the dlss module is told, in the alpha of the specular albedo guide, that what the camera sees moves or changes in a
// way its motion vector does not follow (its bias mask), or that it is new altogether.
const float RAY_HISTORY_FAVOUR_CURRENT = 0.8;
const float RAY_HISTORY_DROP = 1.0;

// Every flag accessor below has one of two shapes: test the bit, or set / clear it.

bool rayCrossedCloud(MainRay ray) { return (ray.stateBits & rayCrossedCloudBit) != 0u; }
void raySetCrossedCloud(inout MainRay ray, bool enabled) {
    ray.stateBits = enabled ? (ray.stateBits | rayCrossedCloudBit) : (ray.stateBits & ~rayCrossedCloudBit);
}

void raySetCameraPath(inout MainRay ray, bool enabled) {
    ray.stateBits = enabled ? (ray.stateBits | rayCameraPathBit) : (ray.stateBits & ~rayCameraPathBit);
}
bool rayCameraPath(MainRay ray) { return (ray.stateBits & rayCameraPathBit) != 0u; }

void raySetBounce(inout MainRay ray, uint bounce) {
    ray.stateBits = (ray.stateBits & ~rayBounceMask) | (bounce & rayBounceMask);
}
uint rayBounce(MainRay ray) {
    return ray.stateBits & rayBounceMask;
}

// In a ray's pad0, for the sky's benefit: the ray carries what the camera sees off or through a surface - a reflection or refraction - rather than light
// gathered for that surface.
const uint RAY_VIEW_BOUNCE_MARK = 1u;

// Minecraft stores textures and tints for display (sRGB), not as reflectance. Lit as stored, everything looked
// washed out: dark planks turned light cream, grass a pale yellow-green, and dark and bright blocks barely differed.
// Raising them to this power gets (close to) the linear colour the lighting expects; 2.2 is the full conversion,
// 1.0 leaves the stored value as it is.
#ifndef VPT_ALBEDO_GAMMA
#    define VPT_ALBEDO_GAMMA 2.2
#endif
// Bedrock compatibility (observed): Bedrock RTX linearises the colour texture with the exact piecewise sRGB curve
// rather than a power. Off by default, so the power above remains Radiante's own look; radiante-pt
// turns it on.
#ifndef VPT_ALBEDO_SRGB_EXACT
#    define VPT_ALBEDO_SRGB_EXACT 0
#endif
vec3 vptSurfaceColourGamma(vec3 stored, float gamma) {
    stored = max(stored, vec3(0.0));
#if VPT_ALBEDO_SRGB_EXACT != 0
    vec3 curved = pow((stored + 0.055) / 1.055, vec3(2.4));
    return mix(stored / 12.92, curved, greaterThan(stored, vec3(0.04045)));
#else
    return pow(stored, vec3(gamma));
#endif
}
#define vptSurfaceColour(stored) vptSurfaceColourGamma((stored), float(VPT_ALBEDO_GAMMA))

#endif
