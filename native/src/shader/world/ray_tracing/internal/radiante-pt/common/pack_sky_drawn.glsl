#ifndef VPT_PACK_SKY_DRAWN_GLSL
#define VPT_PACK_SKY_DRAWN_GLSL

// The picture of a resource pack's sky (common/pack_sky.glsl): what is drawn in a direction, and the light it casts from there.
// Needs textures[].
#include "common/pack_sky.glsl"

vec3 packSkyFetch(ivec2 texel) {
    vec3 c = texelFetch(textures[nonuniformEXT(uint(skyUBO.packSky.x + 0.5))], texel, 0).rgb;
    return any(isnan(c)) || any(isinf(c)) ? vec3(0.0) : max(c, vec3(0.0));
}

// The colour drawn in a direction. A pack that draws in pixels says how many there are to a face, and they stay sharp.
vec3 packSkyDrawn(vec3 dir) {
    vec3 a = abs(dir);
    float m = max(a.x, max(a.y, a.z));
    ivec2 face;
    vec2 c;
    if (a.x >= m) {
        face = ivec2(dir.x > 0.0 ? 0 : 1, 0);
        c = vec2(dir.x > 0.0 ? -dir.z : dir.z, -dir.y);
    } else if (a.y >= m) {
        face = dir.y > 0.0 ? ivec2(2, 0) : ivec2(0, 1);
        c = vec2(dir.x, dir.y > 0.0 ? dir.z : -dir.z);
    } else {
        face = ivec2(dir.z > 0.0 ? 1 : 2, 1);
        c = vec2(dir.z > 0.0 ? dir.x : -dir.x, -dir.y);
    }
    int pixels = max(int(skyUBO.packSky.y + 0.5), 1);
    vec2 at = (c / max(m, 1e-6) * 0.5 + 0.5) * float(pixels);
    ivec2 origin = face * pixels;
    if (skyUBO.packSkyShade.w < 0.0) {
        return packSkyFetch(origin + clamp(ivec2(floor(at)), ivec2(0), ivec2(pixels - 1)));
    }
    at -= 0.5;
    ivec2 corner = ivec2(floor(at));
    vec2 part = at - vec2(corner);
    vec3 sum = vec3(0.0);
    for (int i = 0; i < 4; i++) {
        ivec2 step_ = ivec2(i & 1, i >> 1);
        vec2 near = mix(1.0 - part, part, vec2(step_));
        sum += near.x * near.y * packSkyFetch(origin + clamp(corner + step_, ivec2(0), ivec2(pixels - 1)));
    }
    return sum;
}

// The light it casts along a direction: the attributes' colour and strength, more of it from where the picture is brighter and
// a little of its hue, the same altogether whatever is drawn.
vec3 packSkyCast(vec3 dir) {
    const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
    vec3 mean = packSkyFetch(ivec2(0, 2 * int(skyUBO.packSky.y + 0.5)));
    float level = max(dot(mean, LUMA), 1e-4);
    vec3 drawn = min(packSkyDrawn(dir) / level, vec3(6.0));
    vec3 shape = mix(vec3(1.0), mix(vec3(dot(drawn, LUMA)), drawn, 0.5), clamp(level * 40.0, 0.0, 0.7));
    // What has no direction of its own comes from the whole sky.
    return skyUBO.packSkyLight.rgb * shape *
           (PACK_SKY_SKYLIGHT + (1.0 - skyUBO.packSkyLight.a) * PACK_SKY_SUNLIGHT * 0.5 / 3.14159265);
}

#ifdef VPT_PACK_SKY_SEEN
vec3 packSkySeen(vec3 dir) { return packSkyDrawn(dir) * packSkyShown(); }
#endif

#endif // VPT_PACK_SKY_DRAWN_GLSL
