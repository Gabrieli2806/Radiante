#ifndef VPT_PT_HIT_CONTEXT_GLSL
#define VPT_PT_HIT_CONTEXT_GLSL

// Everything the surface shading knows about the hit it shades: the ray that was traced, how far along it the hit
// is, which triangle of which geometry was hit and where on it, the instance's transforms, and the triangle's
// vertices. The shading reads these from g_hit, which world/flux/flux_surface.glsl fills.
// Needs util/vertex.glsl (vertex types, triangle loads, getGeometryBufferIndex) before it.

struct HitContext {
    vec3 rayOrigin;           // the traced origin and direction, as given to the trace (direction not normalised)
    vec3 rayDir;
    float hitT;               // distance along rayDir to the hit
    uint instanceId;          // instance custom index (also indexes lastObjToWorldMats)
    uint geometryBufferIndex; // getGeometryBufferIndex(instance, geometry)
    uint primitiveId;
    vec3 bary;                // (1 - u - v, u, v)
    mat3 objectToWorld;       // the instance's object-to-world rotation and scale
    mat3 normalMatrix;        // takes object-space normals to world space (used normalised only)
    PositionVertex p0;
    PositionVertex p1;
    PositionVertex p2;
    MaterialVertex m0;
    MaterialVertex m1;
    MaterialVertex m2;
    uint packedData;          // m0.packedData: the surface flags of the triangle
    vec3 planeHitWorldPos;    // rayOrigin + rayDir * hitT, the hit on the triangle's plane
};

HitContext g_hit;

#endif // VPT_PT_HIT_CONTEXT_GLSL
