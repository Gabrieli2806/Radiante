#ifndef VPT_FLUX_AIR_GLSL
#define VPT_FLUX_AIR_GLSL

// The air between the camera and what it sees, and the sun's light in it: the haze of a morning, and the shafts
// between trees and through a window. The PC keeps two grids of the world around the camera, relights thousands of their
// cells a frame and marches every pixel through them (common/fog_march.glsl). Here what the camera sees is cut into cells
// FLUX_AIR_CELL pixels wide and FLUX_AIR_SLICES deep. Each sends one ray to the sun a frame, from another point every time,
// and keeps what it learnt (air.comp); what the light of a column comes to on the way out is added up once (air_sum.comp), and a pixel only
// looks it up at its distance. Needs flux_light.glsl.

const int FLUX_AIR_SLICES = 16;
const int FLUX_AIR_CELL = 12;

#ifndef VPT_SUN_DUST
#    define VPT_SUN_DUST 0
#endif
const float DUST_REACH = 20.0;
const float DUST_STRENGTH = 2.4;
const float DUST_SWIRL = 0.25;

// The share of a cell in the sun, coloured by the glass it came through; a: over how many looks. This frame's slices and
// last frame's, by turns.
#ifdef FLUX_AIR_LIGHT_READ
#    define FLUX_AIR_LIGHT_ACCESS readonly
#else
#    define FLUX_AIR_LIGHT_ACCESS
#endif
layout(set = 5, binding = 60, rgba16f) uniform FLUX_AIR_LIGHT_ACCESS image3D fluxAirLightImage;

#ifndef VPT_WATER_GOD_RAYS
#    define VPT_WATER_GOD_RAYS 0.12
#endif

// With the camera under water the grid holds the sun in that: shafts through the waves (Underwater Light Rays; waterGodRays
//), as far as those reach.
const float FLUX_WATER_SHAFTS = 48.0;
bool fluxAirWet() {
    return worldUBO.skyType == 1 && skyUBO.cameraSubmersionType == 1 && skyUBO.hasBlindnessOrDarkness == 0 &&
           VPT_WATER_GOD_RAYS > 0.0;
}
bool fluxAirLit() {
    return fluxAirWet() || (worldUBO.skyType == 1 && skyUBO.cameraSubmersionType == 3 && skyUBO.hasBlindnessOrDarkness == 0 &&
                             VPT_VOLUMETRIC_LIGHT_MODE != 0 && fogVolumeHasMedium());
}
float fluxAirReach() { return fluxAirWet() ? FLUX_WATER_SHAFTS : fogVolumeReach(); }
ivec2 fluxAirCellsBefore() { return (fluxSizeBefore() + FLUX_AIR_CELL - 1) / FLUX_AIR_CELL; }
ivec2 fluxAirCells() { return (fluxSize() + FLUX_AIR_CELL - 1) / FLUX_AIR_CELL; }
int fluxAirTurn(uint frame) { return int(frame & 1u) * FLUX_AIR_SLICES; }

// How far off a share of the grid's depth is, and back: the slices lie close together near the camera (fogMarchDistance).
float fluxAirDistance(float share, float reach) {
    float curve = reach / 5.0;
    return reach * (exp2(share * log2(curve + 1.0)) - 1.0) / curve;
}
float fluxAirShare(float distance, float reach) {
    float curve = reach / 5.0;
    return log2(max(distance, 0.0) * curve / reach + 1.0) / log2(curve + 1.0);
}

// The fog's own extinction, but for the shafts': how thick it is at a height over the camera, and its hue.
#if VPT_BEDROCK_FOG != 0
vec3 fluxAirHue() { return max(skyUBO.biomeFogChroma.rgb, vec3(0.0)); }
float fluxAirThickness(float rise) {
    vec2 heights = skyUBO.biomeFogHeights.xy;
    return max(skyUBO.biomeFog.a, 0.0) *
           clamp((heights.y - rise - float(worldUBO.cameraPos.y)) / max(heights.y - heights.x, 1.0), 0.0, 1.0);
}
#else
vec3 fluxAirHue() { return vec3(1.0); }
float fluxAirThickness(float rise) { return froxelExtinction(rise + float(worldUBO.cameraPos.y)); }
#endif
// The way through the shafts' air, which thins out towards LIGHT_SHAFT_REACH (fogMediumSource).
float fluxShaftLength(float distance) {
    float fades = clamp((distance - LIGHT_SHAFT_REACH * 0.6) / (LIGHT_SHAFT_REACH * 0.4), 0.0, 1.0);
    return min(distance, LIGHT_SHAFT_REACH) - LIGHT_SHAFT_REACH * 0.4 * fades * fades * fades * (1.0 - 0.5 * fades);
}

#ifdef FLUX_AIR_READ
#include "hooks/dimension_sky.glsl"

// The sums: rgb the sun's light in the air up to the end of each slice, a the fog on the way; behind them the sky's light.
layout(set = 5, binding = 62) uniform sampler3D fluxAirTexture;

// Where on the grid a pixel is. Past the middle of the last cells there is nothing to blend with.
vec2 fluxAirAcross(ivec2 pixel) {
    return min((vec2(pixel) + 0.5) / float(FLUX_AIR_CELL), vec2(fluxAirCells()) - 0.5) /
           vec2(textureSize(fluxAirTexture, 0).xy);
}

// The air's own haze over the distance (aerialPerspective in common/biome_haze.glsl): far land fades towards the sky behind
// it, in every fog mode.
void fluxDistance(vec3 direction, float distance, inout vec3 through, inout vec3 added) {
    if (VPT_AERIAL_PERSPECTIVE <= 0.0 || distance >= INF_DISTANCE) { return; }
    // Radiante's own air, with Bedrock's fog off, hazes the distance already.
    float marched = 0.0;
#if !(defined(VPT_BEDROCK_FOG) && VPT_BEDROCK_FOG != 0)
    if (VPT_VOLUMETRIC_LIGHT_MODE != 0) {
        vec3 scattered, taken;
        volumetricAirMedium(0.0, scattered, taken);
        marched = volumetricLightLuminance(taken) * volumetricAirDensity() * 0.45 * max(skyUBO.fogControls.z, 0.0);
    }
#endif
    vec3 clear, haze;
    aerialPerspective(direction, distance, marched, clear, haze);
    through *= clear.g;
    added = added * clear.g + haze;
}

// The haze of the biome, where the fog's volume does not have it (common/biome_haze.glsl).
void fluxHaze(vec3 direction, float distance, inout vec3 through, inout vec3 added) {
    if (!biomeHazeActive()) { return; }
    bool sky = distance >= INF_DISTANCE;
    float clear;
    vec3 haze;
    biomeHaze(direction, sky, sky ? 0.0 : distance, clear, haze);
    through *= clear;
    added = added * clear + haze;
}

// The air between the camera and what it sees, `distance` away (INF_DISTANCE: the sky): what it lets through and what
// it adds. Water is not here: the view takes it stretch by stretch. `open`: how much of the sky reaches the air there;
// `across`: where on the grid the pixel is.
void fluxAir(vec3 direction, float distance, float open, vec2 across, out vec3 through, out vec3 added) {
    through = vec3(1.0);
    added = vec3(0.0);
    bool sky = distance >= INF_DISTANCE;
    float fogDensity = 2.0 / max(worldUBO.fogEnd - worldUBO.fogStart, 0.01);
    if (skyUBO.hasBlindnessOrDarkness > 0) {
        float reach = 1.0 - 0.5 * skyUBO.fogControls.y;
        float from = worldUBO.fogStart * reach;
        float to = worldUBO.fogEnd * reach;
        float amount = sky ? 1.0 : clamp((distance - from) / max(to - from, 0.01), 0.0, 1.0);
        through = vec3((1.0 - amount * smoothstep(0.0, 0.3, skyUBO.fogControls.x)) * (1.0 - 0.95 * skyUBO.fogControls.y));
        return;
    }
    if (skyUBO.cameraSubmersionType == 0 || skyUBO.cameraSubmersionType == 2) {
        float extinction = -log(MEDIUM_FOG_END_TRANSMITTANCE) / max(float(worldUBO.fogEnd), 0.01);
        vec3 glow = skyUBO.cameraSubmersionType == 0 ?
                        LAVA_GLOW :
                        POWDER_SNOW_COLOR * max(dot(g_skyLight, vec3(0.2126, 0.7152, 0.0722)), POWDER_SNOW_MIN_LIGHT);
        homogeneousMediumSegment(distance, vec3(extinction), glow, through, added);
        return;
    }
    if (skyUBO.cameraSubmersionType == 1) {
        // The water itself is laid on stretch by stretch (fluxWaterStretch); here is the sun in it.
        if (fluxAirWet()) {
            float slices = fluxAirShare(min(distance, FLUX_WATER_SHAFTS), FLUX_WATER_SHAFTS) * float(FLUX_AIR_SLICES);
            added = textureLod(fluxAirTexture, vec3(across, (max(slices, 1.0) - 0.5) / float(2 * FLUX_AIR_SLICES)), 0.0).rgb *
                    min(slices, 1.0);
            if (!finiteVec3(added)) { added = vec3(0.0); }
        }
        return;
    }
    if (packSkyActive()) {
        if (!sky) {
            float clear;
            packSkyFog(distance, clear, added);
            through = vec3(clear);
        }
        return;
    }
    if (worldUBO.skyType != 1) {
        // The End's sky is its fog's colour already.
        if (!sky || worldUBO.skyType == 0) {
            vec3 fog = worldUBO.skyType == 0 ?
                           worldUBO.fogColor.rgb * NETHER_FOG_SCALE :
                           dot(max(worldUBO.fogColor.rgb, vec3(0.0)), vec3(0.2126, 0.7152, 0.0722)) * vec3(1.3, 0.8, 1.85) * 0.15;
#ifndef RADIANTE_HOOK_DIMENSION_SKY_DEFAULT
            // A pack's fog of the Nether and the End (hooks/dimension_sky.glsl).
            if (worldUBO.skyType == 0) {
                hookNetherFog(fog, fogDensity);
            } else {
                hookEndFog(fog, fogDensity);
            }
#endif
            float clear = exp(-max(distance - worldUBO.fogStart, 0.0) * fogDensity);
            through = vec3(clear);
            added = fog * (1.0 - clear);
        }
        fluxHaze(direction, distance, through, added);
    } else if (VPT_VOLUMETRIC_LIGHT_MODE == 0) {
        // No light in the air: the land only fades into the sky behind it.
        if (!sky) {
            float clear = exp(-max(length(direction.xz) * distance - worldUBO.fogStart, 0.0) * fogDensity);
            through = vec3(clear);
            added = mix(texture(skyFull, direction).rgb, celestialOvercastRadiance(), skyUBO.rainGradient) * (1.0 - clear);
        }
        fluxHaze(direction, distance, through, added);
    } else if (fogVolumeHasMedium()) {
        // What the grid adds up to on the way there.
        float reach = fogVolumeReach();
        float range = froxelRange();
        float end = sky ? volumetricMediumMaxDistance() : distance;
        float near = min(end, reach);
        float slices = fluxAirShare(near, reach) * float(FLUX_AIR_SLICES);
        vec3 place = vec3(across, (max(slices, 1.0) - 0.5) / float(2 * FLUX_AIR_SLICES));
        vec4 sun = textureLod(fluxAirTexture, place, 0.0) * min(slices, 1.0);
        added = sun.rgb;
#if VPT_BEDROCK_FOG != 0
        bool lit = fogVolumeHasBiomeFog();
#else
        const bool lit = true;
#endif
        if (lit) { added += textureLod(fluxAirTexture, place + vec3(0.0, 0.0, 0.5), 0.0).rgb * (min(slices, 1.0) * open); }
        through = exp(-(fluxAirHue() * sun.a + fogVeilExtinction() * fluxShaftLength(near)));
        // Past the grid the air goes on, lit as at its edge.
        float to = sky ? max(end, biomeFogSkyReach(direction)) : distance;
        if (reach >= range && to > range) {
            float stretch = to - range;
            vec3 source = fogMediumSource(fogMedium(direction), direction * range, range, vec4(g_airLight * open, open), vec3(0.0));
            vec3 depth = fluxAirHue() * (fluxAirThickness(direction.y * (range + 0.5 * stretch)) * stretch);
            vec3 clear = exp(-depth);
            added += through * max(source, vec3(0.0)) * stretch *
                     mix(vec3(1.0), (1.0 - clear) / max(depth, vec3(1e-6)), greaterThan(depth, vec3(1e-6)));
            through *= clear;
        }
#if VPT_BEDROCK_FOG == 0
        added = softClampVolumetricLight(added);
#endif
        if (!finiteVec3(added) || !finiteVec3(through)) {
            added = vec3(0.0);
            through = vec3(1.0);
        }
    }
    if (worldUBO.skyType == 1) { fluxDistance(direction, distance, through, added); }
}

#if VPT_SUN_DUST
float dustNoise(vec3 at) {
    ivec3 cell = ivec3(floor(at));
    vec3 part = at - vec3(cell);
    part = part * part * (3.0 - 2.0 * part);
    vec4 near, far;
    [[dont_unroll]] for (int i = 0; i < 4; i++) {
        uvec3 corner = uvec3(cell + ivec3(i & 1, i >> 1, 0) + 65536);
        near[i] = float(xxhash32(corner) >> 8u) / 16777216.0;
        far[i] = float(xxhash32(corner + uvec3(0u, 0u, 1u)) >> 8u) / 16777216.0;
    }
    vec4 across = mix(near, far, part.z);
    return mix(mix(across.x, across.y, part.x), mix(across.z, across.w, part.x), part.y);
}

// Dust in the sun that falls into a cave or a dark room: a fine grain in the light of the air, which drifts. Laid where most
// of that light is along the way, so that it stays in the shaft; spread over the whole way the grains would even out. Seen
// towards the sun above all, as dust throws the light on forwards, and only with the camera out of the open: by day, outside,
// the air is bright all round it.
vec3 fluxDust(vec3 direction, float distance, vec2 across) {
    float gloom = 1.0 - smoothstep(0.25, 0.75, clamp(skyUBO.biomeFogHeights.z, 0.0, 1.0));
    if (gloom <= 0.0 || worldUBO.skyType != 1 || VPT_VOLUMETRIC_LIGHT_MODE == 0 || fluxAirWet() || !fogVolumeHasMedium()) {
        return vec3(0.0);
    }
    float reach = fluxAirReach();
    float last = min(distance, DUST_REACH);
    vec3 before = vec3(0.0);
    vec3 light = vec3(0.0);
    vec2 where = vec2(0.0);
    [[dont_unroll]] for (int slice = 0; slice < FLUX_AIR_SLICES; slice++) {
        float start = fluxAirDistance(float(slice) / float(FLUX_AIR_SLICES), reach);
        if (start >= last) { break; }
        float end = fluxAirDistance(float(slice + 1) / float(FLUX_AIR_SLICES), reach);
        vec3 sum = textureLod(fluxAirTexture, vec3(across, (float(slice) + 0.5) / float(2 * FLUX_AIR_SLICES)), 0.0).rgb;
        float share = min((last - start) / (end - start), 1.0);
        vec3 here = max(sum - before, vec3(0.0)) * share;
        before = sum;
        light += here;
        where += vec2(0.5 * (start + min(end, last)), 1.0) * luminance709(here);
    }
    if (where.y <= 1e-7) { return vec3(0.0); }
    float at = where.x / where.y;
    vec3 place = vec3(fract(worldUBO.cameraPos.xyz / 1024.0) * 1024.0) + direction * at;
    float time = worldUBO.windTime;
    place += vec3(sin(time * 0.11), -time * 0.03 + 0.2 * sin(time * 0.17), cos(time * 0.13)) * 0.35;
    // Specks a fortieth of a block across, few of them, and faint swirls a block wide that carry them.
    float swirl = dustNoise(place * 1.7 + 3.0);
    float speck = dustNoise(place * 38.0) * 0.55 + dustNoise(place * 21.0 + 7.0) * 0.45;
    float grain = smoothstep(0.68, 0.86, speck) * (0.4 + 1.2 * swirl) + DUST_SWIRL * max(swirl - 0.45, 0.0);
    // Close to the eye a grain would be a blur as large as a hand, and far off it is smaller than a pixel.
    grain *= smoothstep(0.6, 1.5, at) * (1.0 - smoothstep(0.6 * DUST_REACH, DUST_REACH, at));
    float towards = max(dot(direction, g_sunDirection), 0.0);
    return light * (gloom * grain * mix(0.25, 1.0, towards * towards) * DUST_STRENGTH);
}
#endif

#endif // FLUX_AIR_READ

#endif // VPT_FLUX_AIR_GLSL
