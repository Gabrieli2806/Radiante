#ifndef SVGF_GLSL
#define SVGF_GLSL

// What the four passes of this pack's denoiser share: the images, the settings and how a pixel is described.
//
// The denoiser works on two views of a pixel. On most surfaces they are its diffuse and its specular light, both at the
// surface. On water they are what it reflects and what lies under it, each at the place it appears to be, with a normal
// and a motion of its own: Radiante PT hands them apart (see "A denoiser of your own" in docs/en/shader-packs.md).

#include <radiante/v1/uniforms.glsl>

// The path tracer's outputs, at the numbers every ray tracing or compute pass of a pack finds them.
layout(set = 3, binding = 1, rgba8) uniform readonly image2D diffuseAlbedoImage;
layout(set = 3, binding = 2, rgba8) uniform readonly image2D specularAlbedoImage;
layout(set = 3, binding = 3, rgba16f) uniform readonly image2D normalRoughnessImage;
layout(set = 3, binding = 4, rg16f) uniform readonly image2D motionVectorImage;
layout(set = 3, binding = 5, r16f) uniform readonly image2D linearDepthImage;
layout(set = 3, binding = 6, r16f) uniform readonly image2D specularHitDepthImage;
layout(set = 3, binding = 8, rgba16f) uniform readonly image2D directLightImage;
layout(set = 3, binding = 9, rgba16f) uniform readonly image2D indirectLightImage;
layout(set = 3, binding = 10, rgba16f) uniform readonly image2D specularLightImage;
layout(set = 3, binding = 11, rgba16f) uniform image2D clearImage;
layout(set = 3, binding = 12, rgba16f) uniform readonly image2D emissionImage;
layout(set = 3, binding = 13, rgba16f) uniform readonly image2D fogImage;
layout(set = 3, binding = 14, rgba16f) uniform readonly image2D refractionImage;

// The denoiser's own, by name. A layer a view; those kept from frame to frame hold both frames, two layers each. The
// light beside lava runs into the hundreds and its square past what 16 bits hold: the moments take 32, and the alpha of
// the working image is a deviation, not a variance.
#define SVGF_SET RADIANTE_PACK_SET_RAY_TRACING
layout(set = SVGF_SET, binding = RADIANTE_IMAGE_SVGF_SIGNAL, rgba16f) uniform image2DArray signalImage;
layout(set = SVGF_SET, binding = RADIANTE_IMAGE_SVGF_MOTION, rgba16f) uniform image2DArray motionImage;
layout(set = SVGF_SET, binding = RADIANTE_IMAGE_SVGF_GUIDES, rgba16f) uniform image2DArray guideImage;
layout(set = SVGF_SET, binding = RADIANTE_IMAGE_SVGF_HISTORY, rgba16f) uniform image2DArray historyImage;
layout(set = SVGF_SET, binding = RADIANTE_IMAGE_SVGF_MOMENTS, rgba32f) uniform image2DArray momentsImage;
layout(set = SVGF_SET, binding = RADIANTE_IMAGE_SVGF_WORK, rgba16f) uniform image2DArray workImage;

// Named worldUBO because the settings read as they are now (SVGF_HISTORY, SVGF_BLUR) are defines that look there.
layout(set = 2, binding = 0) uniform WorldNow { RadianteWorld worldUBO; };
layout(set = 2, binding = 1) uniform WorldBefore { RadianteWorld worldBefore; };
layout(set = 2, binding = 2) uniform SkyNow { RadianteSky sky; };

const int VIEWS = 2;
// The albedo is divided out of the light before it is filtered, so the texture stays sharp, and multiplied back after.
const vec3 ALBEDO_FLOOR = vec3(0.05);

// SVGF_PING, a variable of the script in configs.json, turns over every frame: which half of the kept images is last
// frame's.
int layerBefore(int view) { return view + (SVGF_PING ? 0 : VIEWS); }
int layerNow(int view) { return view + (SVGF_PING ? VIEWS : 0); }

float luma(vec3 light) { return dot(light, vec3(0.2126, 0.7152, 0.0722)); }

vec3 finiteLight(vec3 light) {
    return any(isnan(light)) || any(isinf(light)) ? vec3(0.0) : clamp(light, vec3(0.0), vec3(60000.0));
}

vec2 octPack(vec3 n) {
    vec2 p = n.xy / max(abs(n.x) + abs(n.y) + abs(n.z), 1e-6);
    return n.z >= 0.0 ? p : (1.0 - abs(p.yx)) * mix(vec2(-1.0), vec2(1.0), greaterThanEqual(p, vec2(0.0)));
}

vec3 octUnpack(vec2 p) {
    vec3 n = vec3(p, 1.0 - abs(p.x) - abs(p.y));
    if (n.z < 0.0) { n.xy = (1.0 - abs(n.yx)) * mix(vec2(-1.0), vec2(1.0), greaterThanEqual(n.xy, vec2(0.0))); }
    return normalize(n);
}

// The surface a view shows: its normal, its depth along the camera's axis (0: nothing to filter) and its roughness.
struct Guide {
    vec3 normal;
    float depth;
    float roughness;
};

Guide guideAt(ivec2 pixel, int layer) {
    vec4 stored = imageLoad(guideImage, ivec3(pixel, layer));
    return Guide(octUnpack(stored.xy), stored.z, stored.w);
}

// The place a pixel shows at a depth, relative to the camera.
vec3 positionAt(ivec2 pixel, float depth, ivec2 size) {
    vec2 ndc = (vec2(pixel) + 0.5 + worldUBO.jitter) / vec2(size) * 2.0 - 1.0;
    vec4 ray = worldUBO.projectionInverse * vec4(ndc, 0.0, 1.0);
    vec3 view = ray.xyz / ray.w;
    return mat3(worldUBO.shakenViewInverse) * (view * (depth / view.z));
}

#endif
