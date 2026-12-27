#ifndef VPT_PT_HOOK_CONTEXT_GLSL
#define VPT_PT_HOOK_CONTEXT_GLSL

// Needs pt/pt_base_plane.glsl.

// What the surface hook may ask about the texel a hit lies in, and the view it may change: set just before
// hookSurface runs. g_hookViewDir is the direction towards the viewer the surface is shaded with (its reflections and
// highlights); a hook that moves surface.worldPos can point it at the new position. Unused, they compile away.
bool g_hookHasTexel;
vec2 g_hookTexelSize;
vec2 g_hookPlaneUv;
vec3 g_hookPlanePos;
vec3 g_hookDPdu;
vec3 g_hookDPdv;
vec3 g_hookViewDir;
bool g_hookChangesEveryFrame;

// For hookSurface: this surface changes by itself from one frame to the next in a way the motion of what it lies on
// does not follow (a flicker, a shimmer, a texture that scrolls or falls). Where the camera sees it, straight or
// through glass and water, DLSS Ray Reconstruction then takes this frame's colour over its history, as for rain,
// falling snow, lava and particles; otherwise, with the camera still, it would blend the change away. Each pixel so
// marked shows more of this frame's noise: for what changes, not for a whole surface.
void hookChangesEveryFrame() { g_hookChangesEveryFrame = true; }

// The centre of the texture's texel at uv, on the face's plane, in camera-relative world space; worldPos when the
// surface has no texture. Follows the texture as it lies on the face: cross plants, vines, rotated or inset quads.
vec3 hookTexelCentre(vec2 uv, vec3 worldPos) {
    if (!g_hookHasTexel) { return worldPos; }
    vec2 centreUv = (floor(uv * g_hookTexelSize) + 0.5) / g_hookTexelSize;
    return basePlaneWorldPosAtUv(centreUv, g_hookPlaneUv, g_hookPlanePos, g_hookDPdu, g_hookDPdv);
}

#endif // VPT_PT_HOOK_CONTEXT_GLSL
