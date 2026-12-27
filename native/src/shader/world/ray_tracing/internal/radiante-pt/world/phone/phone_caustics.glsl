#ifndef VPT_PHONE_CAUSTICS_GLSL
#define VPT_PHONE_CAUSTICS_GLSL

// The moving net of light the waves throw on what lies under water, for a ray to the sun or moon that was just traced
// (waterSurfaceLight in world/shadow.rahit): 1 where that met no water, or a side of it. Needs phone_trace.glsl.
#include "common/bedrock_caustics.glsl"
#ifndef RADIANTE_HOOK_WATER_WAVES_DEFAULT
#    include "common/fft_water_shaped.glsl"
#endif

float phoneCaustic(vec3 origin, vec3 direction, float depth) {
    if (g_waterEnds >= INF_DISTANCE) { return 1.0; }
    uint i0, i1, i2;
    PositionVertex p0, p1, p2;
    loadTriangleIndices(g_waterFace.x, g_waterFace.y, i0, i1, i2);
    loadTrianglePositions(g_waterFace.x, i0, i1, i2, p0, p1, p2);
    vec3 normal = cross(p1.pos - p0.pos, p2.pos - p0.pos);
    if (abs(normal.y) <= 0.75 * length(normal)) { return 1.0; }
    vec3 place = origin + direction * g_waterEnds + vec3(worldUBO.cameraPos.xyz);
    if (bedrockCausticsAvailable()) { return sampleBedrockCaustic(place.xz, worldUBO.gameTime, depth); }
    vec2 at = fftWaterSurfaceCoord(place, vec3(0.0), vec3(0.0), normalize(normal.y < 0.0 ? -normal : normal));
#ifdef RADIANTE_HOOK_WATER_WAVES_DEFAULT
    return sampleFftWaterCaustic(at, worldUBO.gameTime, direction, depth);
#else
    return sampleFftWaterCausticShaped(at, worldUBO.gameTime, direction, depth, fftWaterWaveShape());
#endif
}

#endif // VPT_PHONE_CAUSTICS_GLSL
