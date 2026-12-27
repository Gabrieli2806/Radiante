#ifndef VPT_PT_REFLECTION_NORMAL_GLSL
#define VPT_PT_REFLECTION_NORMAL_GLSL

// Needs normalizeF (util/height_map.glsl).

/**
 * A shading normal leaned towards the viewer as far as it takes for the mirror reflection of the view in it to stay
 * out of the face (geometricNormal, facing the viewer): halfway between the viewer and that reflection turned up to
 * just over the face, which keeps the side the normal leans to. A normal steeper than 45 degrees off a face seen
 * straight on reflected into the block itself, and a smooth metal's bevels came out as black lines.
 */
vec3 keepReflectionOutOfFace(vec3 normal, vec3 geometricNormal, vec3 viewDir) {
    vec3 mirrored = reflect(-viewDir, normal);
    float above = dot(mirrored, geometricNormal);
    if (above >= 0.05) { return normal; }
    mirrored = normalizeF(mirrored - geometricNormal * (above - 0.05), geometricNormal);
    return normalizeF(viewDir + mirrored, geometricNormal);
}

#endif // VPT_PT_REFLECTION_NORMAL_GLSL
