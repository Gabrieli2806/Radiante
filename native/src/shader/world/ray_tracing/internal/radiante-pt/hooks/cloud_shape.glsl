#ifndef RADIANTE_HOOK_CLOUD_SHAPE_GLSL
#define RADIANTE_HOOK_CLOUD_SHAPE_GLSL

// Hook point (shader packs that extend radiante-pt replace this file). Part of the pack interface: the signatures
// stay as they are within radiante-pt@1.
//
// The shape of radiante-pt's own volumetric clouds (Clouds: Volumetric), at every point a ray looks for them. To draw clouds
// of your own instead, see hooks/clouds.glsl. Both are called many times a pixel: keep them short, a texture or two at most.
//   position  the point, in blocks in the world, carried along by the clouds' wind: what depends on it drifts with them
//   height    how far up in its layer the point is, 0 at the bottom to 1 at the top
//   layer     0 the low heaps of cloud, 1 the sheets over them, 2 the thin streaks on top

// How much of the sky round the point the layer covers, 0 to 1: 0 is no cloud there, more makes them larger and closer
// together.
void hookCloudCoverage(inout float coverage, vec3 position, float height, int layer) {
}

// How thick the cloud is at the point, never below 0: how fast light is lost in it, a block.
void hookCloudDensity(inout float density, vec3 position, float height, int layer) {
}

// Only in this default file: radiante-pt then skips the calls, so its shaders are the same as before the hook
// existed. A pack's file must not define it.
#define RADIANTE_HOOK_CLOUD_SHAPE_DEFAULT 1

#endif
