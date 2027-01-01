#ifndef RADIANTE_HOOK_CLOUD_SHAPE_GLSL
#define RADIANTE_HOOK_CLOUD_SHAPE_GLSL

// The low clouds gather in streets along the wind, with clear sky between them, and have firmer edges. The sheets and streaks
// above them stay as radiante-pt draws them. It shows with Clouds: Volumetric.
#include <radiante/v1/noise.glsl>

void hookCloudCoverage(inout float coverage, vec3 position, float height, int layer) {
#ifdef EXAMPLE_CLOUD_STREETS
    if (layer != 0) { return; }
    // Half a kilometre from street to street, no two alike.
    float across = position.x * 0.8 - position.z * 0.6 + 120.0 * radianteNoise(position.xz * 0.0015);
    float street = 0.5 + 0.5 * cos(across * 6.2831853 / 520.0);
    coverage *= mix(0.35, 1.25, smoothstep(0.2, 0.8, street));
#endif
}

void hookCloudDensity(inout float density, vec3 position, float height, int layer) {
#ifdef EXAMPLE_CLOUD_STREETS
    if (layer == 0) { density *= 1.3; }
#endif
}

#endif
