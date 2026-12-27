#ifndef VPT_PT_SAMPLED_SURFACE_GLSL
#define VPT_PT_SAMPLED_SURFACE_GLSL

// The surface a hit shows, as the path tracer shades it and as a pack's hooks see it (hooks/surface.glsl and others). Radiante
// Flux keeps its own (world/phone/phone_surface.glsl) and fills this one in for them.

struct SampledSurface {
    vec2 uv;
    float depth;
    bool edgeWall;
    vec3 worldPos;
    vec3 geometricNormal;
    vec3 shadingNormal;
    vec4 albedoValue;
    vec4 specularValue;
    vec4 normalValue;
    vec3 tint;
    LabPBRMat mat;
    // The material came from a Bedrock pack's own MER map (see sampleSurfaceState).
    bool authoredMer;
};

#endif // VPT_PT_SAMPLED_SURFACE_GLSL
