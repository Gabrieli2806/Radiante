#ifndef VPT_BEDROCK_HEIGHT_NORMAL_GLSL
#define VPT_BEDROCK_HEIGHT_NORMAL_GLSL

// The normal of a Bedrock pack's height map, for both tracers. Needs textures[], util/height_map.glsl,
// pt/pt_reflection_normal.glsl and two values of the hit: g_frontNormal and g_textureLodUnclamped (pt/pt_material.glsl).

// Bedrock RTX's shading of a texture set's height map. Every texel of it stays
// flat; only across each edge between two texels, a band reaching heightMapPixelEdgeWidth of a texel into both,
// slopes by how much one stands above the other: the normal there is (h(left) - h(right), h(above) - h(below),
// recipHeightMapDepth), normalised, in the face's frame (along u, along v, out of the face). The slopes fade out as a
// texel shrinks to under half a pixel. A smooth normal map made from the heights (the converter's LabPBR one) slopes
// across every texel instead, and gave each block a rough, hammered look the game does not have.
// The two constants are run-time values of the game; 1/12 and 1/4 are the ones documented for them (the MIT
// licensed mcrtx-shader-template). The heights are the converter's copy of the map, in the raw MER's alpha.
const float BEDROCK_HEIGHT_MAP_EDGE_WIDTH = 1.0 / 12.0;
const float BEDROCK_HEIGHT_MAP_DEPTH_RECIP = 0.25;

float bedrockHeightAt(int map, ivec2 texel, ivec2 origin, int spriteSize) {
    // Within the sprite, wrapping at its edges: a block's texture tiles, and the game's atlas repeats each texture
    // past its edges, so the last texel of one block meets the first of the next.
    ivec2 local = texel - origin;
    local -= spriteSize * ivec2(floor(vec2(local) / float(spriteSize)));
    return (texelFetch(textures[nonuniformEXT(map)], origin + local, 0).a * 255.0 - 1.0) / 253.0;
}

bool bedrockHeightMapNormal(int map,
                            vec2 uv,
                            vec2 atlasUvMin,
                            vec2 atlasUvMax,
                            vec3 dPdu,
                            vec3 dPdv,
                            vec3 viewNormal,
                            vec3 viewDir,
                            out vec3 normal) {
    normal = viewNormal;
    ivec2 size = textureSize(textures[nonuniformEXT(map)], 0);
    if (size.x <= 0 || size.y <= 0) { return false; }
    vec2 p = uv * vec2(size);
    ivec2 texel = clampTexelCoord(ivec2(floor(p)), size);
    // 0: no Bedrock material here; 255: a texture the game shades by a normal map, or by nothing.
    float own = texelFetch(textures[nonuniformEXT(map)], texel, 0).a;
    if (own < 0.5 / 255.0 || own > 254.5 / 255.0) { return false; }

    // The sprite the face's texels lie in: the smallest aligned square of 16 texels or more that holds them all.
    ivec2 lo = ivec2(floor(min(atlasUvMin, atlasUvMax) * vec2(size) + 0.01));
    ivec2 hi = max(ivec2(ceil(max(atlasUvMin, atlasUvMax) * vec2(size) - 0.01)) - 1, lo);
    int spriteSize = 16;
    while (spriteSize < 4096 && (lo.x / spriteSize != hi.x / spriteSize || lo.y / spriteSize != hi.y / spriteSize)) {
        spriteSize *= 2;
    }
    ivec2 origin = (lo / spriteSize) * spriteSize;

    // The nearest edge between texels on each axis, and whether this point lies in the band along it.
    vec2 edge = floor(p + 0.5);
    vec2 offset = p - edge;
    vec2 slope = vec2(0.0);
    if (offset.x >= -BEDROCK_HEIGHT_MAP_EDGE_WIDTH && offset.x < BEDROCK_HEIGHT_MAP_EDGE_WIDTH) {
        int e = int(edge.x);
        slope.x = bedrockHeightAt(map, ivec2(e - 1, texel.y), origin, spriteSize) -
                  bedrockHeightAt(map, ivec2(e, texel.y), origin, spriteSize);
    }
    if (offset.y >= -BEDROCK_HEIGHT_MAP_EDGE_WIDTH && offset.y < BEDROCK_HEIGHT_MAP_EDGE_WIDTH) {
        int e = int(edge.y);
        slope.y = bedrockHeightAt(map, ivec2(texel.x, e - 1), origin, spriteSize) -
                  bedrockHeightAt(map, ivec2(texel.x, e), origin, spriteSize);
    }
    if (slope.x == 0.0 && slope.y == 0.0) { return true; }

    vec3 local = normalize(vec3(slope, BEDROCK_HEIGHT_MAP_DEPTH_RECIP));
    // The game's texture level counts a slanted view as a larger footprint; the slopes are gone at level 2.
    float level = max(g_textureLodUnclamped - log2(max(abs(dot(viewNormal, viewDir)), 1e-3)), 0.0);
    local.xy *= clamp(2.0 - level, 0.0, 1.0);
    local.z = max(sqrt(max(1.0 - dot(local.xy, local.xy), 0.0)), 0.01);

    // The face's frame: along u and along v as the texture runs on it, and out of the face; seen from behind, the
    // whole normal turns over with the face.
    vec3 tangent = normalizeF(dPdu - viewNormal * dot(viewNormal, dPdu), vec3(1.0, 0.0, 0.0));
    vec3 bitangent = dPdv - viewNormal * dot(viewNormal, dPdv);
    bitangent = normalizeF(bitangent - tangent * dot(tangent, bitangent), cross(viewNormal, tangent));
    float side = dot(g_frontNormal, viewNormal) < 0.0 ? -1.0 : 1.0;
    normal = normalizeF(side * (tangent * local.x + bitangent * local.y) + viewNormal * local.z, viewNormal);
    // A band's slope leans the normal up to about 76 degrees off the face. Seen along the face, the bands on the far
    // side of every groove then faced away from the camera and drew a black line each, down the whole of a quartz
    // pillar; seen straight on, a band steeper than 45 degrees reflected into the block itself, and every plate of an
    // iron block was ringed in black (keepReflectionOutOfFace).
    normal = keepReflectionOutOfFace(normal, viewNormal, viewDir);
    float facing = dot(normal, viewDir);
    if (facing < 0.15) { normal = normalizeF(normal + viewDir * (0.15 - facing), viewNormal); }
    return true;
}

#endif // VPT_BEDROCK_HEIGHT_NORMAL_GLSL
