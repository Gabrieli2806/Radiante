#ifndef VPT_CAST_LIGHT_GLSL
#define VPT_CAST_LIGHT_GLSL

// The light a block light casts, for the hit shaders and for the phone's tracer. Needs common/block_light_data.glsl.

#include "common/glow_colour.glsl"

// Small lights (torches, lanterns, candles, fire) are a few small faces, so they cast far less than a glowing block
// whose faces are whole: they lit their surroundings weakly next to glowstone. Lights under half a block face
// (a triangle of a full face) are strengthened, up to 5x, toward the light a full block would cast.
// An exact light (a Bedrock pack's glow) casts the light it shows, as in Bedrock
// RTX, where a glowing surface lights the world only through the rays that find it.
#ifdef RADIANTE_HOOK_BLOCK_LIGHT_DEFAULT
vec3 vptCastLight(vec4 radiance, float area) {
    float lift = vptDayLift();
    if (radiance.w > 1.5) { return radiance.rgb * (vptPointLightScale() * lift); }
    if (radiance.w > 0.5) { return vptEmissiveColour(radiance.rgb) * (vptExactLightScale() * lift); }
    float boost = clamp(sqrt(0.5 / max(area, 1e-4)), 1.0, 5.0);
    return vptEmissiveColour(radiance.rgb) * (boost * lift);
}
#else
vec3 vptBlockCastLight(vec4 radiance, float area) {
    float lift = vptDayLift();
    if (radiance.w > 1.5) { return radiance.rgb * (vptPointLightScale() * lift); }
    if (radiance.w > 0.5) { return vptEmissiveColour(radiance.rgb) * (vptExactLightScale() * lift); }
    float boost = clamp(sqrt(0.5 / max(area, 1e-4)), 1.0, 5.0);
    return vptEmissiveColour(radiance.rgb) * (boost * lift);
}

// The light a block light casts, as a pack's hooks/block_light.glsl colours it (radiance.w is its kind).
vec3 vptCastLight(vec4 radiance, float area) {
    vec3 light = vptBlockCastLight(radiance, area);
    hookBlockLight(light, uint(clamp(radiance.w + 0.5, 0.0, 2.0)));
    return light;
}
#endif

#endif // VPT_CAST_LIGHT_GLSL
