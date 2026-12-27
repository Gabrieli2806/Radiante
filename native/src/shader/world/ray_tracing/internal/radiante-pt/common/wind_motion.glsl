#ifndef VPT_WIND_MOTION_GLSL
#define VPT_WIND_MOTION_GLSL

// Where foliage was last frame, for its motion vector: both tracers ask it. Needs worldUBO and last frame's, vptLastWorldUBO.
#include "util/wind.glsl"

/**
 * How far a point of foliage the wind moves (util/wind.glsl) went since the frame before, for its motion vector:
 * the same field the pass that moved it evaluated, now and with last frame's time, strength and camera. hitPos is the
 * point relative to this frame's camera, windCode the code interpolated over its triangle.
 */
vec3 ptWindMotion(vec3 hitPos, float windCode) {
    dvec3 world = worldUBO.cameraPos.xyz + dvec3(hitPos);
    world.xz -= floor(world.xz / double(WIND_PERIOD)) * double(WIND_PERIOD);
    vec3 p = vec3(world);
    vec3 now = windOffset(p, windCode, worldUBO.windTime, worldUBO.windStrength, worldUBO.windWeather) *
               windFadeAt(hitPos, p, windCode);
    // The field is read where the point stands at rest, as the pass read it, not where it has been blown to.
    p -= now;
    vec3 restPos = hitPos - now;
    now = windOffset(p, windCode, worldUBO.windTime, worldUBO.windStrength, worldUBO.windWeather) *
          windFadeAt(restPos, p, windCode);
    vec3 restFromLastCamera = restPos + vec3(worldUBO.cameraPos.xyz - vptLastWorldUBO.cameraPos.xyz);
    vec3 before = windOffset(p, windCode, vptLastWorldUBO.windTime, vptLastWorldUBO.windStrength,
                             vptLastWorldUBO.windWeather) *
                  windFadeAt(restFromLastCamera, p, windCode);
    return now - before;
}

#endif // VPT_WIND_MOTION_GLSL
