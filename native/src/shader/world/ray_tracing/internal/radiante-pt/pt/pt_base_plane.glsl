#ifndef VPT_PT_BASE_PLANE_GLSL
#define VPT_PT_BASE_PLANE_GLSL

// The place on a face's plane where its texture is at uv, from one place where it is known.

vec3 basePlaneWorldPosAtUv(vec2 uv,
                           vec2 referenceUv,
                           vec3 referenceWorldPos,
                           vec3 dPduWorld,
                           vec3 dPdvWorld) {
    vec2 uvOffset = uv - referenceUv;
    return referenceWorldPos + dPduWorld * uvOffset.x + dPdvWorld * uvOffset.y;
}

#endif // VPT_PT_BASE_PLANE_GLSL
