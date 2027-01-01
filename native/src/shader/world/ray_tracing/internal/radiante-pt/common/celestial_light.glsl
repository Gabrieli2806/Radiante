#ifndef VPT_CELESTIAL_LIGHT_GLSL
#define VPT_CELESTIAL_LIGHT_GLSL

// What the sun, the moon or what stands in for them sends a surface nothing shades: attenuated by the atmosphere
// (transmittance LUT, or Bedrock's own table) and by biome fog, and faded near the horizon. Needs transLUT, worldUBO
// and skyUBO declared before it.

#include "common/celestial.glsl"
#include "common/bedrock_atmosphere.glsl"
#include "common/biome_fog_light.glsl"
#include "common/pack_sky.glsl"

// Atmosphere transmittance from radius r at sun cosine mu, in the LUT's parameterisation (see trans_lut.frag).
vec3 vptShadowTransmittance(float r, float mu) {
    vec2 lutCoord = vec2(clamp(mu * 0.5 + 0.5, 0.0, 1.0),
                         clamp((r - VPT_ATMOSPHERE_RG) / (VPT_ATMOSPHERE_RT - VPT_ATMOSPHERE_RG), 0.0, 1.0));
    return sampleTexture(transLUT, lutCoord, false).rgb;
}

// Light arriving at the ray origin from the sun (sun above the horizon) or the moon.
vec3 vptShadowCelestialRadiance(vec3 origin, vec3 toSun) {
    if (!(toSun.y > 0)) {
        return VPT_MOON_RADIANCE * worldUBO.moonBrightness * celestialMoonLitFraction();
    }
    // The planet's centre sits RG below the world origin.
    vec3 fromCentre = origin - vec3(0.0, -VPT_ATMOSPHERE_RG, 0.0);
    float radius = length(fromCentre);
    float sunCos = clamp(dot(fromCentre / max(radius, 1e-6), toSun), -1.0, 1.0);
    radius = clamp(radius, VPT_ATMOSPHERE_RG, VPT_ATMOSPHERE_RT);
    vec3 atmosphere = bedrockAtmosphereActive() ? bedrockSunlight(toSun.y) : vptShadowTransmittance(radius, sunCos);
    return (VPT_SUN_RADIANCE * worldUBO.sunBrightness) * atmosphere;
}

// The light of the sun or the moon at the ray's origin, or of what stands in for it.
vec3 vptCelestialLight(vec3 origin) {
    // A lightning flash takes the sun's or moon's place while it lasts (celestial.glsl).
    float lightning = lightningFlash();
    if (lightning > 1e-3) {
        return LIGHTNING_RADIANCE * lightning;
    }

    // The End has no sun or moon; its only sky light is the flash.
    if (worldUBO.skyType == 2) {
        return END_FLASH_RADIANCE * endFlashIntensity();
    }

    // A pack's sky has the light the pack and the game give it, and neither the sun nor the moon.
    if (packSkyActive()) {
        return packSkySunlight();
    }

    vec3 toSun = celestialSunDirection();
    float worldHeight = origin.y + float(worldUBO.cameraPos.y);

    const float BEDROCK_SUN_SCALE = 0.8;
    if (bedrockAtmosphereActive()) {
        // Bedrock RTX's own sun/moon light for this time of day (bedrock_atmosphere.glsl), already faded at the
        // horizon, scaled by the Day/Night Brightness settings relative to their defaults (0.25 and 0.35).
        float brightnessScale = toSun.y >= 0.0 ? worldUBO.sunBrightness / 0.25
                                               : worldUBO.moonBrightness / 0.35 * celestialMoonLitFraction();
        // The sun's direct light a little under Bedrock's (BEDROCK_SUN_SCALE): at full strength daylight read harsh,
        // sunlit ground near white. The sky's light is left as it is, so the meter is not handed the whole cut back.
        vec3 bedrockLight = bedrockCelestialLight(toSun.y) * brightnessScale * (toSun.y >= 0.0 ? BEDROCK_SUN_SCALE : 1.0);
        bedrockLight *= biomeFogLightTransmittance(worldHeight, toSun);
        return bedrockLight;
    }

    vec3 light = vptShadowCelestialRadiance(origin, toSun);
    light *= biomeFogLightTransmittance(worldHeight, toSun);

    // Fade the light in over the last 0.3 of height above (or below) the horizon as a quarter sine, so sunrise and
    // moonrise do not switch on. (Bedrock's sun table, above, already includes this fade.)
    const float horizonBand = 0.3;
    // The height is that of the body giving the light: by night the moon's, whose path can lean apart from the sun's.
    float lightHeight = toSun.y > 0 ? toSun.y : celestialMoonDirection().y;
    if (abs(lightHeight) < horizonBand) {
        light *= sin(PI / (2 * horizonBand) * abs(lightHeight));
    }

    return light;
}

#endif // VPT_CELESTIAL_LIGHT_GLSL
