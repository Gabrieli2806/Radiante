#ifndef RADIANTE_HOOK_WIND_GLSL
#define RADIANTE_HOOK_WIND_GLSL

// Grass bends in waves that run over a meadow, leaves are calmer, and seaweed sways wider. It shows with Wind on.
void hookWind(inout vec3 offset, vec3 place, int kind, float weight, float time, float strength, float weather) {
#ifdef EXAMPLE_WAVING_GRASS
    if (kind == RADIANTE_WIND_LEAVES) {
        offset *= 0.6;
    } else if (kind == RADIANTE_WIND_WATER) {
        offset.xz *= 1.6;
    } else {
        // A whole number of waves over the 4096 blocks after which place starts over, so that there is no seam.
        float wave = sin(dot(place.xz, vec2(0.8, 0.6) * 6.2831853 * 640.0 / 4096.0) - 2.4 * time);
        offset.xz += vec2(0.8, 0.6) * (0.07 * weight * strength * weather * max(wave, 0.0));
    }
#endif
}

#endif
