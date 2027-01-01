#ifndef VPT_FROXEL_FOG_GLSL
#define VPT_FROXEL_FOG_GLSL

// How far the volumetric fog reaches, and how much of the light it takes along the way.
//
// Needs worldUBO and skyUBO.

#ifndef VPT_VOLUMETRIC_LIGHT_MAX_DISTANCE
#    define VPT_VOLUMETRIC_LIGHT_MAX_DISTANCE 128.0
#endif

#ifndef VPT_BEDROCK_FOG
#    define VPT_BEDROCK_FOG 0
#endif
#ifndef VPT_BEDROCK_FOG_G
#    define VPT_BEDROCK_FOG_G 0.6
#endif

// Bedrock RTX's volume reaches 50 blocks (observed).
const float BEDROCK_FOG_RANGE = 50.0;

float froxelRange() {
#if VPT_BEDROCK_FOG != 0
    return BEDROCK_FOG_RANGE;
#else
    return clamp(VPT_VOLUMETRIC_LIGHT_MAX_DISTANCE, 48.0, 192.0);
#endif
}

#ifndef VPT_ATMOSPHERE_BETA_R
#    define VPT_ATMOSPHERE_BETA_R vec3(0.000005802, 0.000013558, 0.0000331)
#endif
#ifndef VPT_ATMOSPHERE_BETA_M
#    define VPT_ATMOSPHERE_BETA_M vec3(0.000021)
#endif

// Keep RGB extinction for original RTX; a luminance scalar cannot represent coloured absorption.
vec3 froxelBedrockExtinctionRGB(float worldY) {
    vec2 heights = skyUBO.biomeFogHeights.xy;
    float height = clamp((heights.y - worldY) / max(heights.y - heights.x, 1.0), 0.0, 1.0);
    float density = worldUBO.skyType == 1 ? max(skyUBO.biomeFog.a, 0.0) : 0.0;
    return max(skyUBO.biomeFogChroma.rgb, vec3(0.0)) * density * height;
}

// The medium's extinction per block at a world height, (volumetricAirMedium and the biome fog), as one
// luminance.
float froxelExtinction(float worldY) {
#if VPT_BEDROCK_FOG != 0
    // The pack's air: extinction per channel scaled by the height profile (full below max_density_height, none
    // from zero_density_height up), as one luminance.
    return max(dot(froxelBedrockExtinctionRGB(worldY), vec3(0.2126, 0.7152, 0.0722)), 1e-6);
#endif
    float sunHeight = abs(normalize(skyUBO.sunDirection).y);
    float airDensity = mix(1.0, 0.7, smoothstep(0.05, 0.35, sunHeight));
    vec3 betaR = VPT_ATMOSPHERE_BETA_R * 18.0;
    vec3 betaM = VPT_ATMOSPHERE_BETA_M * mix(18.0, 54.0, skyUBO.rainGradient);
    vec3 air = (betaR + betaM * 1.15) * airDensity * 0.45 * max(skyUBO.fogControls.z, 0.0);
    return max(dot(air + froxelBedrockExtinctionRGB(worldY), vec3(0.2126, 0.7152, 0.0722)), 1e-6);
}

#endif
