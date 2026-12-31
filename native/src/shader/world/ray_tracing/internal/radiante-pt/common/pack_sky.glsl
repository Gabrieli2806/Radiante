#ifndef VPT_PACK_SKY_GLSL
#define VPT_PACK_SKY_GLSL

// The sky a resource pack draws (docs/dev/pack-sky.md), in place of the world's own: no sun, moon, stars, clouds or weather but
// what the pack drew. It is six faces in one texture (prism/render/pack_sky.cpp), in linear light.
//
// It is seen as it was drawn, whatever the eye is opened to, and so is the fog that goes with it: a sky is a picture, made to be
// looked at. What it casts on the world is another matter, as bright as the game says the sky's light is: its colour and strength
// come from the environment attributes, its direction from the pack, and the picture only says from which side more of it comes.
//
// Here is what needs no more than skyUBO, and with VPT_PACK_SKY_SEEN worldUBO and lightMeter; what reads the picture is in
// common/pack_sky_drawn.glsl.

const uint SKY_TYPE_PACK = 3u;

// The brightness white is shown at. The tone curve brings what is near white down a little.
#ifndef PACK_SKY_WHITE
#    define PACK_SKY_WHITE 1.15
#endif
// What a clear noon's sun and sky give the ground, on radiante-pt's scale (common/bedrock_atmosphere.glsl).
#ifndef PACK_SKY_SUNLIGHT
#    define PACK_SKY_SUNLIGHT 1.6
#endif
#ifndef PACK_SKY_SKYLIGHT
#    define PACK_SKY_SKYLIGHT 0.22
#endif

bool packSkyActive() { return skyUBO.skyType == SKY_TYPE_PACK; }

vec3 packSkyLinear(vec3 c) {
    return mix(c / 12.92, pow((max(c, vec3(0.0)) + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
}

// The light of the body in the sky the pack named, on a surface that faces it.
vec3 packSkySunlight() { return skyUBO.packSkyLight.rgb * (skyUBO.packSkyLight.a * PACK_SKY_SUNLIGHT); }

#ifdef VPT_PACK_SKY_SEEN
// What a colour is multiplied by to be seen as it is: the eye's opening undone.
float packSkyShown() {
    float exposure = 1.0;
    if (lightMeter.bedrockMeter.w == 1.0) {
        exposure = exp2(clamp(lightMeter.bedrockMeter.x, -1.0, 6.0)) * clamp(lightMeter.daylight.y, 0.05, 1.0);
    }
    return PACK_SKY_WHITE / max(exposure, 1e-4);
}

// The game's fog under such a sky, by the distances and the colour the environment attributes set, which is what the sky is
// drawn into at the horizon: what it leaves of what lies behind it, and what it adds. As in the game there are two, and the
// thicker counts: the place's, and the one that hides where the world loaded ends, over its last tenth. One ramp from the
// first's beginning to the second's end would close far too soon.
void packSkyFog(float distance, out float clear, out vec3 added) {
    float amount = clamp((distance - worldUBO.fogStart) / max(worldUBO.fogEnd - worldUBO.fogStart, 0.01), 0.0, 1.0);
    float edge = abs(skyUBO.packSkyShade.w);
    float edgeFade = clamp(edge * 0.1, 4.0, 64.0);
    amount = max(amount, clamp((distance - edge + edgeFade) / edgeFade, 0.0, 1.0));
    clear = 1.0 - amount;
    added = packSkyLinear(worldUBO.fogColor.rgb) * (packSkyShown() * amount);
}

// The light there is even in the shade (ambient_light_color), on a white surface.
vec3 packSkyShade() { return packSkyActive() ? skyUBO.packSkyShade.rgb * packSkyShown() : vec3(0.0); }
#endif

#endif // VPT_PACK_SKY_GLSL
