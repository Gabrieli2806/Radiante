#ifndef VPT_PHONE_HOOKS_GLSL
#define VPT_PHONE_HOOKS_GLSL

// The hook points of shader packs that see a surface or the light on it (hooks/), with what the path tracer has at hand
// where it calls them (pt/pt_shade_default.glsl, pt/pt_direct.glsl), so a pack's file serves both. With radiante-pt's own
// empty hooks nothing of this is left in a shader. Included by phone_surface.glsl, after its PhoneSurface.
//
// The path tracer shades a hit in one shader, and what a pack's hookSurface keeps in globals is still there when
// hookDirectLight and the hooks of hooks/ray_origins.glsl run. Here the light has shaders of its own: phoneSun runs
// hookSurface again on the surface it loads, for what the pack tells from the surface's flags, and how far the pack moves
// the shadow rays, which it tells from the texture, is kept with the surface (g_phoneShadowOffset).

// Which bounce of the path the surfaces of this pass are on: 0 for what the camera sees, through glass and water too.
#ifndef PHONE_BOUNCE
#    define PHONE_BOUNCE 1u
#endif

#include "util/height_map.glsl"
#include "pt/pt_hit_context.glsl"
#include "pt/pt_sampled_surface.glsl"
#include "pt/pt_reflection_normal.glsl"
#include "pt/pt_base_plane.glsl"
// How open to the rain a surface is, for a pack that asks (vptGroundWetness): a ray that gathers light goes by Minecraft's sky
// light, as by the columns of the world it is a third of what a phone's shader may hold. What the camera sees has it from
// weather.comp.
float g_phoneOpen = 0.0;
#ifndef VPT_GROUND_OPEN_KNOWN
#    define VPT_GROUND_OPEN_KNOWN g_phoneOpen
#endif
#include "common/rain_wetness.glsl"
#include "common/water_ripples.glsl"
#include "world/phone/phone_clouds.glsl"
#ifndef RADIANTE_HOOK_WATER_WAVES_DEFAULT
#    include "common/fft_water_shaped.glsl"
#endif
// In the path tracer's order: a pack's later files read what its earlier ones declare.
#include "hooks/weather_surface.glsl"
#include "hooks/footprints.glsl"
#include "common/player_shadows.glsl"
#include "pt/pt_hook_context.glsl"
#include "hooks/water_surface.glsl"
#include "hooks/surface.glsl"
#include "hooks/direct_light.glsl"
#include "hooks/cloud_shadow.glsl"
#include "pt/pt_translucency.glsl"

// How far a pack has the shadow rays of the surface loaded start from it (hookShadowOffset).
vec3 g_phoneShadowOffset = vec3(0.0);

// The surface as the hooks see it, and what they made of it taken back.
SampledSurface phoneSampled(PhoneSurface s) {
    SampledSurface surface;
    surface.uv = g_phoneUv;
    surface.depth = 0.0;
    surface.edgeWall = false;
    surface.worldPos = s.position;
    surface.geometricNormal = s.face;
    surface.shadingNormal = s.normal;
    surface.albedoValue = vec4(s.tint, s.alpha);
    surface.specularValue = vec4(0.0);
    surface.normalValue = vec4(0.0);
    surface.tint = s.tint;
    surface.mat = s.mat;
    surface.authoredMer = false;
    return surface;
}
void phoneTakeSampled(SampledSurface surface, inout PhoneSurface s) {
    s.position = surface.worldPos;
    s.face = surface.geometricNormal;
    s.normal = surface.shadingNormal;
    s.mat = surface.mat;
    s.tint = surface.tint;
}

// ---- The waves of water as a pack shapes them (hooks/water_waves.glsl)

FftWaterSample phoneWaves(vec2 place) {
#ifdef RADIANTE_HOOK_WATER_WAVES_DEFAULT
    return sampleFftWater(place, worldUBO.gameTime);
#else
    return sampleFftWaterShaped(place, worldUBO.gameTime, fftWaterWaveShape());
#endif
}

vec3 phoneBedrockWaves(vec3 place, vec3 face, vec3 view, float width) {
#ifdef RADIANTE_HOOK_WATER_WAVES_DEFAULT
    return bedrockWaterNormal(place, face, view, width, face.y < 0.0);
#else
    return bedrockWaterNormalShaped(place, face, view, width, face.y < 0.0, fftWaterWaveShape());
#endif
}

// ---- The light of the sun and the moon

// What the light is multiplied by at a surface, `response` (the BRDF times the cosine) as a pack has it for light from
// `direction`: hooks/direct_light.glsl, then the shadow of its clouds (hooks/cloud_shadow.glsl).
// `loaded`: the surface is one that phoneLoadSurface gave, not one phoneSurface has just worked out.
void phoneSunHooks(PhoneSurface s, vec3 view, vec3 direction, bool loaded, inout vec3 response) {
#ifndef RADIANTE_HOOK_DIRECT_LIGHT_DEFAULT
#    ifndef RADIANTE_HOOK_SURFACE_DEFAULT
    // For what it keeps in globals: the surface has its changes already.
    if (loaded) {
        SampledSurface again = phoneSampled(s);
        hookSurface(again, s.flags, PHONE_BOUNCE);
    }
#    endif
    hookDirectLight(phoneSampled(s), view, direction, dot(direction, s.face), response);
    response = max(response, vec3(0.0));
#endif
#ifndef RADIANTE_HOOK_CLOUD_SHADOW_DEFAULT
    if (response.r + response.g + response.b > 0.0) { response *= clamp(hookCloudShadow(s.position, direction), 0.0, 1.0); }
#endif
    // Radiante's own volumetric clouds.
    response *= phoneCloudVisible(s.position, direction);
}

// The sun's light a dull surface out of the picture sends back, were nothing in between, as a pack has it: with its colour.
// Right after phoneSurface.
vec3 phoneSunSentBack(PhoneSurface s, vec3 view, vec3 direction, vec3 light) {
    vec3 response = s.mat.albedo * (INV_PI * max(dot(s.face, direction), 0.0));
    if (response.r + response.g + response.b <= 0.0) { return vec3(0.0); }
    phoneSunHooks(s, view, direction, false, response);
    return response * light;
}

// How soft the pack has the sun's shadows, 1 as they are and 0 hard.
float phoneShadowSoftness() {
#ifdef RADIANTE_HOOK_SHADOW_SOFTNESS
    return worldUBO.skyType == 1 ? clamp(hookShadowSoftness(), 0.0, 1.0) : 1.0;
#else
    return 1.0;
#endif
}

// A ray from the surface loaded to a light, moved to where the pack has it start (hooks/ray_origins.glsl): it still goes to
// the same point of a lamp, while the sun's keeps its direction and narrows to the sun's middle as the pack's shadows harden.
void phoneMoveRay(bool sun, vec3 middle, inout vec3 origin, inout vec3 direction, inout float reach) {
#ifndef RADIANTE_HOOK_RAY_ORIGINS_DEFAULT
    if (sun) {
        origin += g_phoneShadowOffset;
        direction = normalize(mix(middle, direction, phoneShadowSoftness()));
        return;
    }
    vec3 to = origin + direction * reach - (origin + g_phoneShadowOffset);
    float length_ = length(to);
    origin += g_phoneShadowOffset;
    if (length_ > 1e-4) {
        direction = to / length_;
        reach = length_;
    }
#endif
}

// A reflection, started where the pack has it start: turned by as much as the view of that point reflects differently from
// the view of the surface, so that all that share a point show the same (ptHookMoveReflection in pt/pt_shade_default.glsl).
// Only right after phoneSurface, which has run hookSurface.
void phoneMoveReflection(vec3 eye, vec3 incident, vec3 normal, vec3 shaded, inout vec3 origin, inout vec3 direction) {
#ifndef RADIANTE_HOOK_RAY_ORIGINS_DEFAULT
    vec3 offset = hookReflectionOffset();
    if (!(dot(offset, offset) > 0.0)) { return; }
    vec3 moved = direction + reflect(normalize(shaded + offset - eye), normal) - reflect(incident, normal);
    if (dot(moved, moved) < 1e-8 || dot(moved, normal) * dot(direction, normal) <= 0.0) { return; }
    origin += offset;
    direction = normalize(moved);
#endif
}

#endif // VPT_PHONE_HOOKS_GLSL
