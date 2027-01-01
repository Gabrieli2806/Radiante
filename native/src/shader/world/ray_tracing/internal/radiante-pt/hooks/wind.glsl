#ifndef RADIANTE_HOOK_WIND_GLSL
#define RADIANTE_HOOK_WIND_GLSL

// Hook point (shader packs that extend radiante-pt replace this file). Part of the pack interface: the signature
// stays as it is within radiante-pt@1.
//
// How the wind moves a plant (Wind has to be on). Called for every corner of a plant near the camera, where the plants are
// moved, and again where the upscaler is told how far they went, with last frame's time: the same arguments must always give
// the same answer. None of the uniforms is there, only what is handed in.
//   offset    how far the corner is moved from where it grows, in blocks, as radiante-pt moves it
//   place     where the wind is read for it, in blocks, x and z from 0 to 4096, where they start over. For a plant the middle
//             of its block at the corner's height; for leaves and vines the corner itself, which the next block shares: go by
//             place alone, or the treetops crack open
//   kind      RADIANTE_WIND_GROUND grass, flowers, crops, sugar cane; RADIANTE_WIND_LEAVES leaves, vines, lily pads;
//             RADIANTE_WIND_WATER seagrass and kelp
//   weight    how far the corner is from where the plant is held: 0 at the foot, 1 at the top of a block, 2 two blocks up
//   time      seconds of game time
//   strength  Wind Strength, 1 at 100 %
//   weather   1 in clear weather, up to 1.5 in rain and 2 in a thunderstorm
void hookWind(inout vec3 offset, vec3 place, int kind, float weight, float time, float strength, float weather) {
}

// Only in this default file: radiante-pt then skips the call, so its shaders are the same as before the hook
// existed. A pack's file must not define it.
#define RADIANTE_HOOK_WIND_DEFAULT 1

#endif
