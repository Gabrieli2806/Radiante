#ifndef VPT_FLUX_SOFT_GLSL
#define VPT_FLUX_SOFT_GLSL

// The light that takes a denoiser, a quarter of the picture's pixels at a time (fluxSoftPixel): where a cell's light was
// worked out, and whether two cells are on the same surface.

// A place in half floats: relative to the camera, so as exact as it is near. The normal in ten bits, five each way.
// A bit more tells metal: its light is what it sends back, colour and all, and that of what lies beside it is not.
const float FLUX_METAL_PLACE = 1024.0;
vec4 fluxPackPlace(vec3 position, vec3 normal, bool metal) {
    vec2 steps = floor(clamp(octEncode(normal) * 0.5 + 0.5, 0.0, 1.0) * 31.0 + 0.5);
    return vec4(position, steps.x + steps.y * 32.0 + (metal ? FLUX_METAL_PLACE : 0.0));
}
bool fluxPlaceMetal(vec4 place) { return place.w >= FLUX_METAL_PLACE; }
const vec4 FLUX_NOWHERE = vec4(0.0, 0.0, 0.0, -1.0);
vec3 fluxPlaceNormal(vec4 place) {
    float turned = fluxPlaceMetal(place) ? place.w - FLUX_METAL_PLACE : place.w;
    float row = floor(turned / 32.0);
    return octDecode(vec2(turned - row * 32.0, row) / 31.0 * 2.0 - 1.0);
}

// How far a place may stand off a surface to still be on it: more, the further away.
float fluxReachOff(vec3 position) { return 0.006 * length(position) + 0.03; }

// 0 to 1: whether light found at `other` is light on the surface at `position`.
float fluxSameSurface(vec3 position, vec3 normal, float off, vec4 other) {
    if (other.w < 0.0) { return 0.0; }
    float apart = abs(dot(normal, other.xyz - position)) / off;
    float turned = dot(normal, fluxPlaceNormal(other));
    return max(1.0 - apart * apart, 0.0) * smoothstep(0.75, 0.95, turned);
}

#endif // VPT_FLUX_SOFT_GLSL
