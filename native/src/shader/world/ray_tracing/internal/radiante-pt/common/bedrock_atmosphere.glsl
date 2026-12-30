#ifndef VPT_BEDROCK_ATMOSPHERE_GLSL
#define VPT_BEDROCK_ATMOSPHERE_GLSL

// The moon's own direction for the glow it gives the sky by night.
#include "common/celestial.glsl"

// The Bedrock style atmosphere (VPT_BEDROCK_ATMOSPHERE): like Bedrock RTX it does not scatter light through an atmosphere, it
// looks its sky and its sunlight up in two small pictures. They are Radiante's own, made by dev/atmosphere.py; nothing is
// read from a Bedrock install. A player puts others in radiante/atmosphere/, a shader pack replaces the textures sky_table
// and sky_light_table (docs/en/atmosphere.md).
//
// sky.png, of any size: SKY_STRIPS strips from top to bottom, one for every hour and a half from noon to midnight, the fifth
// at the moment the sun sets. In a strip the top row is the zenith and the bottom one the horizon; on the left is the side
// of the sun, on the right the one opposite. Colours as they are seen, at the brightness of the day: the shader dims the
// evening and the night (bedrockSkyScale), as a picture has too few steps for a dark sky.
// sky_light.png: one row, the colour of the sun's light from noon to sunset in its left half and of the moon's in its right.
layout(set = 5, binding = 37) uniform sampler2D bedrockSkyTexture;
layout(set = 5, binding = 38) uniform sampler2D bedrockLutTexture;

#ifndef VPT_BEDROCK_ATMOSPHERE
#    define VPT_BEDROCK_ATMOSPHERE 0
#endif
#ifndef VPT_BEDROCK_SKY_INTENSITY
#    define VPT_BEDROCK_SKY_INTENSITY 1.0
#endif

const float SKY_STRIPS = 9.0;
// The light of the sun at noon and of the full moon at its highest, on a surface facing them.
const float SKY_SUNLIGHT = 2.0;
const float SKY_MOONLIGHT = 0.0025;

bool bedrockAtmosphereActive() { return VPT_BEDROCK_ATMOSPHERE != 0; }

vec3 bedrockSrgbToLinear(vec3 c) {
    return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
}

// Where the time of day is in both pictures: 0 with the sun overhead, a half on the horizon, 1 at midnight.
float bedrockDayCoord(float sunHeight) {
    return acos(clamp(sunHeight, -1.0, 1.0)) / PI;
}

// How much of the noon sun is left with it this high; none on the horizon, so that nothing jumps as the moon takes over.
float bedrockSunShare(float sunHeight) { return smoothstep(0.0, 0.32, sunHeight); }

// The colour of the light at this time of day.
vec3 bedrockLightColour(float sunHeight) {
    float width = float(textureSize(bedrockLutTexture, 0).x);
    // The sun's half and the moon's do not blend into each other.
    float at = bedrockDayCoord(sunHeight) * width;
    at = sunHeight >= 0.0 ? clamp(at, 0.5, 0.5 * width - 0.5) : clamp(at, 0.5 * width + 0.5, width - 0.5);
    return bedrockSrgbToLinear(textureLod(bedrockLutTexture, vec2(at / width, 0.5), 0.0).rgb);
}

// The light of the sun, or by night of the moon, on a surface facing it.
vec3 bedrockCelestialLight(float sunHeight) {
    float strength = sunHeight >= 0.0 ? SKY_SUNLIGHT * bedrockSunShare(sunHeight)
                                      : SKY_MOONLIGHT * smoothstep(0.0, 0.2, -sunHeight);
    return bedrockLightColour(sunHeight) * strength;
}

// How bright the sky's picture stands for: from the day's to the night's, a fortieth of it, evenly by stops.
float bedrockSkyScale(float sunHeight) {
    return 0.72 * exp2(-5.17 * (1.0 - smoothstep(-0.35, 0.3, sunHeight)));
}

vec3 bedrockSkyStripSample(float strip, float across, float down) {
    vec2 size = vec2(textureSize(bedrockSkyTexture, 0));
    float height = size.y / SKY_STRIPS;
    // Half a texel in from the strips beside it.
    vec2 at = vec2(0.5 + across * (size.x - 1.0), strip * height + 0.5 + down * (height - 1.0));
    return bedrockSrgbToLinear(textureLod(bedrockSkyTexture, at / size, 0.0).rgb);
}

// The sky's radiance in this direction, in the units of the Java sky (VPT_BEDROCK_SKY_INTENSITY scales it).
vec3 bedrockSkyRadiance(vec3 dir, vec3 sunDir) {
    dir = normalize(dir);
    vec2 flatDir = dir.xz;
    vec2 flatSun = sunDir.xz;
    float across = 0.5;
    if (dot(flatDir, flatDir) > 1e-8 && dot(flatSun, flatSun) > 1e-8) {
        across = acos(clamp(dot(normalize(flatDir), normalize(flatSun)), -1.0, 1.0)) / PI;
    }
    // Below the horizon the horizon goes on.
    float down = 1.0 - 2.0 * asin(clamp(dir.y, 0.0, 1.0)) / PI;
    float strip = (SKY_STRIPS - 1.0) * bedrockDayCoord(sunDir.y);
    float first = min(floor(strip), SKY_STRIPS - 2.0);
    vec3 table = mix(bedrockSkyStripSample(first, across, down), bedrockSkyStripSample(first + 1.0, across, down),
                     strip - first);
    // And the glow around the sun (the moon by night): 0.05 x max(cos, 0)^7 of the light's colour, part of the sky
    // that lights the world as much as of the one the camera sees.
    vec3 toLight = sunDir.y >= 0.0 ? sunDir : celestialMoonDirection();
    // By night the glow is the moon's, and it follows its phase as its light does (celestialMoonLitFraction).
    float glowPhase = sunDir.y >= 0.0 ? 1.0 : celestialMoonLitFraction();
    vec3 glow = 0.05 * pow(max(dot(dir, normalize(toLight)), 0.0), 7.0) * bedrockCelestialLight(sunDir.y) * glowPhase;
    return (table + glow) * bedrockSkyScale(sunDir.y) * VPT_BEDROCK_SKY_INTENSITY;
}

// The sunlight's colour and strength for a sun this high, as a factor on the sun's radiance.
vec3 bedrockSunlight(float sunHeight) {
    return bedrockLightColour(sunHeight) * bedrockSunShare(sunHeight);
}

#endif
