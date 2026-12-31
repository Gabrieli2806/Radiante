#ifndef VPT_FOG_MARCH_GLSL
#define VPT_FOG_MARCH_GLSL

// What the volumetric fog is made of along a ray: how thick the air is and how it scatters the sun, the sky and the
// lamps towards the eye. Radiante Flux marches it through the grid it lights (world/flux/flux_air.glsl).
//
// Needs worldUBO, skyUBO, skyFull, finiteFloat / finiteVec3, common/celestial.glsl, hooks/fog.glsl,
// common/fog_medium.glsl and common/froxel_fog.glsl.

#include "common/biome_fog_profile.glsl"

// How much of the block lights the air scatters: a soft glow, not a lit wall of haze across a street of signs.
const float FROXEL_BLOCK_LIGHT_GLOW = 0.12;

// The medium a pixel's ray crosses, as factors of what reaches each point: the light it scatters towards the eye per
// block is sun * (sunAir + sunShaft * shaftFade + (sunFog + sunFog2 * h) * h) + sky * (skyAir + skyFog * h)
// + block * (blockAir + blockShaft * shaftFade + blockFog * h), with h the biome fog's height profile and shaftFade
// the light shafts' fade with distance.
#ifndef VPT_FOG_VEIL_DIMMING
#    define VPT_FOG_VEIL_DIMMING 0.25
#endif

// The light shafts' air per block near the camera (it fades out by LIGHT_SHAFT_REACH): what it scatters of the sun,
// before the phase.
float fogVeilDensity() {
#if VPT_BEDROCK_FOG != 0
    return max(VPT_LIGHT_SHAFTS, 0.0) * max(skyUBO.fogControls.z, 0.0);
#else
    return max(VPT_LIGHT_SHAFTS, 0.0);
#endif
}

// How much the shafts' air takes from what is behind it, per block (Fog Veil Dimming: a share of what it scatters).
// Without it the veil only ever added light: distant lava and lights kept their whole glow under a pale lift, and
// never faded into the air in front of them. All of it would take as much as the air scatters, which dims the
// daytime distance too far; a quarter fades a glow into the fog and keeps the land's contrast.
float fogVeilExtinction() {
    return fogVeilDensity() * clamp(VPT_FOG_VEIL_DIMMING, 0.0, 1.0);
}

struct FogMedium {
    vec3 sunAir;
    float sunShaft;
    vec3 sunFog;
    vec3 sunFog2;
    vec3 skyAir;
    vec3 skyFog;
    vec3 blockAir;
    float blockShaft;
    vec3 blockFog;
};

// Whether the pack's (biome's) fog is in the air at all; without it Bedrock's fog is only the light shafts.
bool fogVolumeHasBiomeFog() {
    return biomeFogDensity() * max(skyUBO.biomeFog.r, max(skyUBO.biomeFog.g, skyUBO.biomeFog.b)) > 0.0;
}

// Whether there is anything in the air to light: Bedrock's fog without the pack's fog and without light shafts (set
// to none, or gone in full rain, which hides the sun) has none, and then neither the cells nor the pixels do any
// work. In rain every pixel used to march an empty volume.
bool fogVolumeHasMedium() {
#if VPT_BEDROCK_FOG != 0
    float shafts = max(VPT_LIGHT_SHAFTS, 0.0) * max(skyUBO.fogControls.z, 0.0);
    return (shafts > 0.0 && (skyUBO.rainGradient < 0.98 || fogVeilExtinction() > 0.0)) || fogVolumeHasBiomeFog();
#else
    return true;
#endif
}

// How far out the air has anything to show: with Bedrock's fog and no biome fog, only the light shafts, which fade
// out by LIGHT_SHAFT_REACH.
float fogVolumeReach() {
#if VPT_BEDROCK_FOG != 0
    if (!fogVolumeHasBiomeFog()) { return min(froxelRange(), LIGHT_SHAFT_REACH); }
#endif
    return froxelRange();
}

FogMedium fogMedium(vec3 rayDir) {
    FogMedium medium;
    vec3 lightDir = celestialLightDirection();
    float cosTheta = clamp(dot(rayDir, lightDir), -1.0, 1.0);
    float shaftPhase = mix(INV_4_PI, min(henyeyGreenstein(cosTheta, 0.5), 2.0), 0.5);
#if VPT_BEDROCK_FOG != 0
    // Bedrock RTX's volumetric fog (observed structure): the pack's air medium, lit by the sun with
    // Henyey-Greenstein scattering normalised by 1/pi, and by the sky; the sunlit part scales with the square of the
    // height profile, the sky part with it once. The anisotropy g is a run-time value in Bedrock (UNKNOWN;
    // VPT_BEDROCK_FOG_G). Light shafts as Radiante's own air has them: the air near the camera scatters the sunlight
    // it is lit by, sun only, so a dark room stays dark around the beam; Light Shafts and Volumetric Fog Strength set
    // how much. (The pack's fog alone is zero without Biome Ambiance, and a few thousandths a block with it.)
    vec3 sigmaS = biomeFogChroma() * biomeFogDensity() * clamp(skyUBO.biomeFog.rgb, vec3(0.0), vec3(1.0));
    float g = clamp(VPT_BEDROCK_FOG_G, -0.95, 0.95);
    float phase = (1.0 - g * g) / pow(abs(1.0 + g * g - 2.0 * g * cosTheta), 1.5) / PI;
    medium.sunAir = vec3(0.0);
    medium.sunShaft = max(VPT_LIGHT_SHAFTS, 0.0) * max(skyUBO.fogControls.z, 0.0) * shaftPhase;
    // In full rain the sun is gone (sampleVolumetricDirectionalLight).
    if (skyUBO.rainGradient >= 0.98) { medium.sunShaft = 0.0; }
    medium.sunFog = vec3(0.0);
    medium.sunFog2 = sigmaS * phase;
    medium.skyAir = vec3(0.0);
    medium.skyFog = sigmaS * biomeFogAmbient(rayDir) / PI;
    medium.blockAir = vec3(0.0);
    medium.blockShaft = 0.0;
    medium.blockFog = vec3(0.0);
#else
    // Radiante's own air (the per-pixel march's medium, integrateVolumetricFog): the air, its light shafts and the
    // biome's fog. Block lights scatter evenly in every direction, by the shafts' density near the camera, the
    // biome's fog and the air.
    vec3 sigmaS;
    vec3 sigmaT;
    volumetricAirMedium(cosTheta, sigmaS, sigmaT);
    float airDensity = volumetricAirDensity();
    float fogStrength = max(skyUBO.fogControls.z, 0.0);
    vec3 airSigmaS = sigmaS * airDensity * max(VPT_VOLUMETRIC_LIGHT_SCATTERING_STRENGTH, 0.0) * fogStrength;
    vec3 airSigmaT = sigmaT * airDensity * 0.45 * fogStrength;
    vec3 biome = biomeFogChroma() * biomeFogDensity() * clamp(skyUBO.biomeFog.rgb, vec3(0.0), vec3(1.5));
    float biomePhase = mix(INV_4_PI, min(henyeyGreenstein(cosTheta, VPT_BIOME_FOG_FORWARD), 4.0), 0.6);
    vec3 ambient = biomeFogAmbient(rayDir);
    float glow = INV_4_PI * FROXEL_BLOCK_LIGHT_GLOW;
    medium.sunAir = airSigmaS;
    medium.sunShaft = max(VPT_LIGHT_SHAFTS, 0.0) * shaftPhase;
    medium.sunFog = biome * biomePhase * max(VPT_BIOME_FOG_SCATTERING, 0.0);
    medium.sunFog2 = vec3(0.0);
    medium.skyAir = ambient * airSigmaT * 0.35;
    medium.skyFog = ambient * biome;
    medium.blockAir = airSigmaT * 0.35 * glow;
    medium.blockShaft = max(VPT_LIGHT_SHAFTS, 0.0) * glow;
    medium.blockFog = biome * glow;
#endif
    return medium;
}

vec3 fogMediumSource(FogMedium medium, vec3 position, float distance, vec4 sunSky, vec3 block) {
    float h = biomeFogHeightProfile(position.y + float(worldUBO.cameraPos.y));
    float shaftFade = 1.0 - smoothstep(LIGHT_SHAFT_REACH * 0.6, LIGHT_SHAFT_REACH, distance);
    return sunSky.rgb * (medium.sunAir + medium.sunShaft * shaftFade + (medium.sunFog + medium.sunFog2 * h) * h) +
           sunSky.a * (medium.skyAir + medium.skyFog * h) +
           block * (medium.blockAir + medium.blockShaft * shaftFade + medium.blockFog * h);
}

#endif
