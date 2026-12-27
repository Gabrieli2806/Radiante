#ifndef VPT_PLAYER_SHADOWS_GLSL
#define VPT_PLAYER_SHADOWS_GLSL

// Which lights the player's own body stops in first person, as a pack has it (hookPlayerShadow in hooks/ray_origins.glsl), and
// where the light of what the player holds comes from (hookHeldLightPosition). Radiante's own answers are none and the hand.
// The kinds have names before the hook file is read.
#define RADIANTE_PLAYER_BLOCK_LIGHT 0u
#define RADIANTE_PLAYER_HELD_LIGHT 1u
#define RADIANTE_PLAYER_BOUNCE 2u

#include "hooks/ray_origins.glsl"

// PLAYER_MASK or nothing, for a ray of the first person's.
uint vptOwnBodyMask(uint light) {
#ifdef RADIANTE_HOOK_PLAYER_SHADOWS
    return hookPlayerShadow(light) ? PLAYER_MASK : 0u;
#else
    return 0u;
#endif
}

vec4 vptHeldLightFrom(vec4 held) {
#ifdef RADIANTE_HOOK_HELD_LIGHT_POSITION
    return vec4(hookHeldLightPosition(held.xyz), held.w);
#else
    return held;
#endif
}

#endif // VPT_PLAYER_SHADOWS_GLSL
