#ifndef VPT_PHONE_SOFT_GLSL
#define VPT_PHONE_SOFT_GLSL

// The light that takes a denoiser, a quarter of the picture's pixels at a time (phoneSoftPixel): where a cell's light was
// worked out, and whether two cells are on the same surface.

// A place in half floats: relative to the camera, so as exact as it is near. The normal in ten bits, five each way.
vec4 phonePackPlace(vec3 position, vec3 normal) {
    vec2 steps = floor(clamp(octEncode(normal) * 0.5 + 0.5, 0.0, 1.0) * 31.0 + 0.5);
    return vec4(position, steps.x + steps.y * 32.0);
}
const vec4 PHONE_NOWHERE = vec4(0.0, 0.0, 0.0, -1.0);
vec3 phonePlaceNormal(vec4 place) {
    float row = floor(place.w / 32.0);
    return octDecode(vec2(place.w - row * 32.0, row) / 31.0 * 2.0 - 1.0);
}

// How far a place may stand off a surface to still be on it: more, the further away.
float phoneReachOff(vec3 position) { return 0.006 * length(position) + 0.03; }

// 0 to 1: whether light found at `other` is light on the surface at `position`.
float phoneSameSurface(vec3 position, vec3 normal, float off, vec4 other) {
    if (other.w < 0.0) { return 0.0; }
    float apart = abs(dot(normal, other.xyz - position)) / off;
    float turned = dot(normal, phonePlaceNormal(other));
    return max(1.0 - apart * apart, 0.0) * smoothstep(0.75, 0.95, turned);
}

#endif // VPT_PHONE_SOFT_GLSL
