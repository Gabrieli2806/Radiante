#ifndef VPT_PHONE_VIEW_GLSL
#define VPT_PHONE_VIEW_GLSL

// What the camera's view passes on its way to a surface, on phones. The air between is in phone_air.glsl.

#include "hooks/underwater_fog.glsl"

// A vanilla cloud's face: its share of the view and the light it shows (world/stages/clouds_rchit.glsl, its sunlight
// without a shadow ray of its own).
vec3 phoneCloud(PhoneSurface s, vec3 direction) {
    float facing = dot(s.normal, g_sunDirection);
    float phase = max(max(facing, 0.0), clamp((abs(facing) + 0.4) / 1.4, 0.0, 1.0) * 0.6);
    float peak = max(s.colour.r, max(s.colour.g, s.colour.b));
    vec3 tint = peak > 1e-3 ? s.colour / peak : vec3(1.0);
    vec3 dry = g_sunLight * (INV_PI * phase * 0.65) + texture(skyFull, vec3(0.0, 1.0, 0.0)).rgb * 1.6;
    float shade = s.face.y > 0.5 ? 0.9 : (s.face.y < -0.5 ? 0.45 : 0.65);
    float day = smoothstep(-0.3, 0.3, celestialSunDirection().y);
    vec3 wet = vec3(0.1 * shade * day * mix(1.0, 0.6, skyUBO.thunderGradient)) + LIGHTNING_RADIANCE * (lightningFlash() * 0.25);
    return tint * mix(dry, wet, skyUBO.rainGradient);
}

// The light on something seen through (smoke, a portal, ice, a name tag), with no ray for it: the sky's share, the sun
// where it is in the open, and a lamp's near one.
vec3 phoneVeilLight(PhoneSurface s) {
    float open = s.light.y * s.light.y;
#ifdef VPT_PHONE_FACES_GLSL
    // A pane of glass is a face of the world as any other: the light on it is known, lamps and all. Without it stained glass
    // round a lamp was as good as clear.
    FluxLight known = fluxLight(s, vec2(0.5), fluxTurn());
    if (radianteIsWater(s.flags) && abs(s.face.y) > 0.5) { known = fluxLightLevel(s, known); }
    if (known.looks >= 4.0) { return known.soft + g_sunLight * (INV_PI * max(dot(s.face, g_sunDirection), 0.0)) * known.sun; }
#endif
    return g_skyLight * (open * open * (0.5 + 0.5 * s.normal.y)) + phoneLampLight(s) * 0.4 + phoneSunGuess(s);
}

// How much of a stretch in water counts (Bedrock Water Distance Limit).
float phoneWaterCounts(float distance) {
#if VPT_MEDIUM_DISTANCE_CLAMP != 0
    return min(distance, 50.0);
#else
    return distance;
#endif
}

// The water round the camera where neither a pack nor the biome says what it takes and scatters (waterMediumActive): the view
// fades into a colour over a distance, which a pack may change (hooks/underwater_fog.glsl). As world/main/main_fog.glsl.
void phoneWaterFog(inout PhoneView view, float distance, float open, inout vec3 shown) {
    bool biome = skyUBO.waterFog.a > 0.5;
    float visibility = biome ? skyUBO.waterFog.a : UNDERWATER_VISIBILITY;
    vec3 tint = biome ? max(skyUBO.waterFog.rgb, vec3(0.0)) : UNDERWATER_FOG_TINT;
    float shallow = waterBodyShallowness();
    visibility *= mix(1.0, UNDERWATER_SMALL_BODY_VISIBILITY, shallow);
    tint *= mix(1.0, UNDERWATER_SMALL_BODY_BRIGHTNESS, shallow);
#ifndef RADIANTE_HOOK_UNDERWATER_FOG_DEFAULT
    hookUnderwaterFog(tint, visibility);
    tint = max(tint, vec3(0.0));
    visibility = max(visibility, 0.01);
#endif
    float clear = exp(-min(distance, visibility * 4.0) / visibility);
    float ambient = luminance709(texture(skyFull, vec3(0.0, 1.0, 0.0)).rgb) * mix(0.2, 1.0, clamp(open, 0.0, 1.0));
    float deep = biome ? exp(-waterCameraDepth() * UNDERWATER_DEPTH_DIMMING / visibility) : 1.0;
    ambient *= min(deep, luminance709(underwaterDaylightColumn()));
    // Then the game's own fog, in the water's colour.
    const vec3 water = vec3(0.0, 0.48, 0.65);
    float left = exp(-max(distance - worldUBO.fogStart, 0.0) * 2.0 / max(worldUBO.fogEnd - worldUBO.fogStart, 0.01));
    shown += view.through * (tint * (ambient * UNDERWATER_FOG_LIGHT * (1.0 - clear)) * water * left + water * (0.01 * (1.0 - left)));
    view.through *= water * (clear * left);
}

// A stretch of the view through water: what it leaves of the light behind, and what of its own it adds.
void phoneWaterStretch(inout PhoneView view, vec3 origin, vec3 direction, float distance, inout vec3 shown) {
    vec4 water = unpackUnorm4x8(view.water);
    // No tint is the biome's own (waterMediumOf).
    uint tint = water.r + water.g + water.b > 0.0 ? view.water | 0xFF000000u : 0u;
    vec3 clear, glow;
    // The water round a camera under it is seen from inside: all of its glow. The sun in it comes in shafts (phone_air.glsl).
    bool own = skyUBO.cameraSubmersionType == 1 && (view.flags & PHONE_PAST_WATER) == 0u;
    if (own && !waterMediumActive()) {
        phoneWaterFog(view, distance, water.a, shown);
        return;
    }
    waterMediumSegmentTinted(distance, own ? VPT_WATER_DENSITY : waterLightDensity(), origin, direction, tint, clear, glow);
    // Water Scattering is 2 as it comes.
    glow *= (own ? 1.0 : waterMediumBounceAmbient(1u)) * water.a * (0.5 * max(VPT_WATER_SCATTERING, 0.0));
    shown += view.through * glow;
    view.through *= clear;
}

// How much of the view's last stretch, `distance` long, is in the water it is in.
float phoneWaterReach(ivec2 pixel, uint flags, float distance) {
    if ((flags & PHONE_WATER_ENDS) != 0u) {
        distance = min(distance, uintBitsToFloat(imageLoad(phoneStateImage, ivec3(pixel, PHONE_SURFACE)).x));
    }
    return phoneWaterCounts(distance);
}

#endif // VPT_PHONE_VIEW_GLSL
