#ifndef VPT_PT_BINDINGS_GLSL
#define VPT_PT_BINDINGS_GLSL

// The descriptors the ray tracing passes read, in one place, and the libraries of common/ that read them.

layout(set = 5, binding = 0) uniform sampler2D transLUT;
layout(set = 5, binding = 2) uniform samplerCube skyFull;

layout(set = 1, binding = 0) uniform accelerationStructureEXT topLevelAS;

layout(set = 1, binding = 1) readonly buffer BLASOffsets {
    uint offsets[];
}
blasOffsets;

layout(set = 2, binding = 0) uniform WorldUniform {
    WorldUBO worldUBO;
};

layout(set = 2, binding = 1) uniform LastWorldUniform {
    WorldUBO lastWorldUBO;
};

// The incident light meter (tone mapping's metering mode "incident"): one sample per cell of a 16 x 16 grid.
layout(set = 2, binding = 3) buffer LightMeterBuffer {
    vec4 samples[256];
    vec4 daylight;
    vec4 bedrockMeter; // the Bedrock meter's state, from exposure.comp (see there).
    // The samples over time: the light accumulated and its frames, and the surface it
    // lies on (render-space point, and its face's axis as 1 to 6).
    vec4 sampleHistory[256];
    vec4 sampleSurface[256];
}
lightMeter;

layout(set = 2, binding = 2) uniform SkyUniform {
    SkyUBO skyUBO;
};

// These libraries read the uniforms above and declare textures of their own.
#include "common/celestial.glsl"
#include "common/volumetric_cloud.glsl"
#include "common/water_medium.glsl"
#include "common/reflection_guide.glsl"
#include "common/biome_fog_light.glsl"
#define VPT_PACK_SKY_SEEN 1
#include "common/pack_sky.glsl"
#include "common/bedrock_atmosphere.glsl"

// (Binding 0, the picture, is declared by world/flux/flux_pass.glsl.)
layout(set = 3, binding = 1, rgba8) uniform image2D diffuseAlbedoImage;
layout(set = 3, binding = 2, rgba8) uniform image2D specularAlbedoImage;
layout(set = 3, binding = 3, rgba16f) uniform image2D normalRoughnessImage;
layout(set = 3, binding = 4, rg16f) uniform image2D motionVectorImage;
layout(set = 3, binding = 5, r16f) uniform image2D linearDepthImage;
layout(set = 3, binding = 6, r16f) uniform image2D specularHitDepthImage;
layout(set = 3, binding = 7, r16f) uniform image2D firstHitDepthImage;
layout(set = 5, binding = 32, r16f) uniform image2D postStarCloudTransmittanceImage;

#endif // VPT_PT_BINDINGS_GLSL
