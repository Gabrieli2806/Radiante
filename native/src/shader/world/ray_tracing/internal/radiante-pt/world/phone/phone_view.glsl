#ifndef VPT_PHONE_VIEW_GLSL
#define VPT_PHONE_VIEW_GLSL

// What the camera's view passes on its way to a surface, on phones. The air between is in phone_air.glsl.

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

// The surface of water with its waves, as far as there are any (pt/pt_material.glsl).
vec3 phoneWaterNormal(PhoneSurface s, vec3 direction, float width) {
    vec3 place = s.position + vec3(worldUBO.cameraPos.xyz);
    if (VPT_WATER_SURFACE_MODE == 1u) {
        // Waves worked out rather than drawn; along the axes, as the top of water is always level.
        vec2 slope = sampleFftWater(vec2(place.x, -place.z), worldUBO.gameTime).slope * VPT_WATER_WAVE_STRENGTH;
        return normalize(vec3(-slope.x, s.face.y, -slope.y));
    }
    return VPT_WATER_SURFACE_MODE == 2u && bedrockWaterAvailable() ?
               bedrockWaterNormal(place, s.face, -direction, width, s.face.y < 0.0) :
               s.face;
}

// The light on something seen through (smoke, a portal, ice, a name tag), with no ray for it: the sky's share, the sun
// where it is in the open, and a lamp's near one.
vec3 phoneVeilLight(PhoneSurface s) {
    float open = s.light.y * s.light.y;
    return g_skyLight * (open * open * (0.5 + 0.5 * s.normal.y)) + phoneLampLight(s) * 0.4 + phoneSunGuess(s);
}

// A stretch of the view through water: what it leaves of the light behind, and what of its own it adds.
void phoneWaterStretch(inout PhoneView view, vec3 origin, vec3 direction, float distance, inout vec3 shown) {
    vec4 water = unpackUnorm4x8(view.water);
    // No tint is the biome's own (waterMediumOf).
    uint tint = water.r + water.g + water.b > 0.0 ? view.water | 0xFF000000u : 0u;
    vec3 clear, glow;
    // The water round a camera under it is seen from inside: all of its glow, and the sun's light in it without the
    // shadows that break that into shafts (waterGodRays in pt/pt_volumetric.glsl).
    bool own = skyUBO.cameraSubmersionType == 1 && (view.flags & PHONE_PAST_WATER) == 0u;
    waterMediumSegmentTinted(distance, own ? VPT_WATER_DENSITY : 1.0, origin, direction, tint, clear, glow);
    glow *= (own ? 1.0 : waterMediumBounceAmbient(1u)) * water.a;
    if (own) {
        vec3 taken = max(waterMediumExtinction(VPT_WATER_DENSITY), vec3(1e-4));
        glow += g_airLight * (water.a * henyeyGreenstein(dot(direction, g_sunDirection), 0.4)) *
                max(skyUBO.waterAlbedo.rgb, vec3(0.0)) * max(skyUBO.waterExtinction.rgb, vec3(0.0)) *
                (vec3(1.0) - exp(-taken * min(distance, 48.0))) / taken;
    }
    shown += view.through * glow;
    view.through *= clear;
}

// How much of the view's last stretch, `distance` long, is in the water it is in.
float phoneWaterReach(ivec2 pixel, uint flags, float distance) {
    if ((flags & PHONE_WATER_ENDS) != 0u) {
        distance = min(distance, uintBitsToFloat(imageLoad(phoneStateImage, ivec3(pixel, PHONE_SURFACE)).x));
    }
    return min(distance, 50.0);
}

#endif // VPT_PHONE_VIEW_GLSL
