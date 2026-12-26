#ifndef VPT_GLOW_COLOUR_GLSL
#define VPT_GLOW_COLOUR_GLSL

// The colours glowing surfaces show and cast, for the ray generation and hit shaders and for the phone's tracer.

// The colour of the light a block casts, from its glowing texels. Bedrock RTX takes it a tenth of the way to grey
// (its emissive desaturation); vanilla's glowing textures are pale, though, and at that a room lit by glowstone was a
// pale olive and one lit by shroomlight a light tan, the light reading white. Taken the other way, a little more
// coloured than the texels: glowstone lights a room amber and shroomlight orange. At twice as coloured shroomlight
// lit a room deep red. Lava keeps Bedrock's tenth (its glow below; its light, emission.cpp, which knows this -0.3).
const float VPT_EMISSIVE_DESATURATION = -0.3;
const float VPT_BEDROCK_EMISSIVE_DESATURATION = 0.1;

vec3 vptEmissiveColour(vec3 colour) {
    float luminance = dot(colour, vec3(0.2126, 0.7152, 0.0722));
    return max(mix(colour, vec3(luminance), VPT_EMISSIVE_DESATURATION), vec3(0.0));
}

vec3 vptLavaGlowColour(vec3 colour) {
    float luminance = dot(colour, vec3(0.2126, 0.7152, 0.0722));
    return mix(colour, vec3(luminance), VPT_BEDROCK_EMISSIVE_DESATURATION);
}

// The colour a glowing surface the camera sees shows: its light's, more coloured still. A glow is shown brighter than
// the surfaces round it, where the tone mapper keeps less of the colour.
const float VPT_SEEN_GLOW_SATURATION = 1.4;

vec3 vptSeenGlowColour(vec3 colour) {
    vec3 glow = vptEmissiveColour(colour);
    float luminance = dot(glow, vec3(0.2126, 0.7152, 0.0722));
    return max(vec3(luminance) + (glow - vec3(luminance)) * VPT_SEEN_GLOW_SATURATION, vec3(0.0));
}

#endif // VPT_GLOW_COLOUR_GLSL
