#ifndef VPT_PHONE_SURFACE_GLSL
#define VPT_PHONE_SURFACE_GLSL

// The surface a ray met, on phones.

// Everything the pixel's own surface shows. A ray that only gathers light or goes on through does without the relief of
// a normal map, a glint and a mob's hurt overlay.
#ifndef PHONE_IN_FULL
#    define PHONE_IN_FULL 0
#endif

vec3 phoneNormalize(vec3 direction, vec3 fallback) {
    float length2 = dot(direction, direction);
    return length2 > 1e-12 ? direction * inversesqrt(length2) : fallback;
}

struct PhoneSurface {
    vec3 position;     // relative to the camera
    vec3 face;         // the face's normal, turned to the ray
    vec3 normal;       // the shading normal
    LabPBRMat mat;     // as the light on it is worked out
    vec3 tint;         // its colour, linear, before a glowing texel's was held down
    vec3 stored;       // its colour as the texture has it, times the vertex colour
    vec3 colour;       // the vertex colour alone: the biome's tint of water
    float alpha;       // how much of it is there
    bool behind;       // met from behind, as its triangle is wound
    vec3 emissionTint;
    float vertexGlow;
    vec2 light;        // Minecraft's own block and sky light there, 0 to 1
    uint flags;
    uint mode;
    uint group;
};

// How an instance stands and where, relative to the camera.
mat4 phoneTransform(uint instance) {
    uint first = entityTransforms.firstEntity.x;
    return instance < first ? lastObjToWorldMats.mat[instance] : entityTransforms.objectToWorld[instance - first];
}

PhoneSurface phoneSurface(PhoneHit hit, vec3 direction, float coneRadius) {
    uint i0, i1, i2;
    PositionVertex p0, p1, p2;
    MaterialVertex m0, m1, m2;
    loadTriangle(hit.geometry, hit.primitive, i0, i1, i2, p0, p1, p2, m0, m1, m2);

    PhoneSurface s;
    mat4 stands = phoneTransform(hit.instance);
    // On the triangle itself, not along the ray: that one is written down with too few digits for the rays that leave from
    // here not to meet the surface they start on.
    s.position = (stands * vec4(hit.bary.x * p0.pos + hit.bary.y * p1.pos + hit.bary.z * p2.pos, 1.0)).xyz;
    s.flags = m0.packedData;
    s.mode = getAlphaMode(s.flags);
    s.group = hitGroups.groups[hit.geometry];
    s.vertexGlow = dot(hit.bary, vec3(m0.albedoEmission, m1.albedoEmission, m2.albedoEmission));
    s.emissionTint = hit.bary.x * m0.emissionTint + hit.bary.y * m1.emissionTint + hit.bary.z * m2.emissionTint;
    // 0 to 240, sixteen to a level.
    s.light = clamp((hit.bary.x * vec2(m0.lightUV) + hit.bary.y * vec2(m1.lightUV) + hit.bary.z * vec2(m2.lightUV)) / 240.0,
                    0.0, 1.0);

    // The edges turned first and crossed after: right under any scale, too.
    vec3 edge1 = mat3(stands) * (p1.pos - p0.pos);
    vec3 edge2 = mat3(stands) * (p2.pos - p0.pos);
    vec3 wound = phoneNormalize(cross(edge1, edge2), vec3(0.0, 1.0, 0.0));
    s.behind = dot(wound, direction) > 0.0;
    s.face = s.behind ? -wound : wound;
    s.normal = s.face;

    vec4 colour = hasColorLayer(s.flags) ?
                      hit.bary.x * m0.colorLayer + hit.bary.y * m1.colorLayer + hit.bary.z * m2.colorLayer :
                      vec4(1.0);
    vec4 texel = vec4(1.0);
    vec4 specular = vec4(0.0);
    vec4 normalMap = vec4(0.5, 0.5, 1.0, 1.0);
    vec4 mer = vec4(0.0);
    vec3 dPdu = edge1;
    vec3 dPdv = edge2;
    bool textured = hasTexture(s.flags);
    bool mapped = false;
    if (textured) {
        vec2 uv = hit.bary.x * m0.textureUV + hit.bary.y * m1.textureUV + hit.bary.z * m2.textureUV;
        computedposduDv(vec3(0.0), edge1, edge2, m0.textureUV, m1.textureUV, m2.textureUV, dPdu, dPdv);
        if (radianteIsGlass(s.flags) && !radianteIsHeld(s.flags)) {
            // Its frames only where it ends (common/seamless_glass.glsl), and half a texel inside its own picture.
            vec2 least = min(m0.textureUV, min(m1.textureUV, m2.textureUV));
            vec2 most = max(m0.textureUV, max(m1.textureUV, m2.textureUV));
            vec2 half_ = 0.5 / vec2(textureSize(textures[nonuniformEXT(m0.textureID)], 0));
            uv = seamlessGlassUniform(s.flags) ?
                     seamlessGlassUniformUV(m0.textureUV, m1.textureUV, m2.textureUV) :
                     seamlessGlassUV(uv, hit.bary.x * p0.pos + hit.bary.y * p1.pos + hit.bary.z * p2.pos, dPdu, dPdv, s.flags);
            uv = clamp(uv, least + half_, max(most - half_, least + half_));
        }
        float lod = lodWithCone(textures[nonuniformEXT(m0.textureID)], uv, coneRadius, dPdu, dPdv);
        TextureMapEntry maps = mapping.entries[m0.textureID];
        if (maps.specular >= 0) {
            // At full detail, its glow above all: see sampleSurfaceState (pt/pt_material.glsl).
            specular = textureLod(textures[nonuniformEXT(maps.specular)], uv, 0.0);
            if (specular.a > 0.5 / 255.0 && specular.a < 254.5 / 255.0) { lod = 0.0; }
        }
#if PHONE_IN_FULL
        if (maps.normal >= 0) {
            normalMap = textureLod(textures[nonuniformEXT(maps.normal)], uv, min(lod, 2.0));
            mapped = true;
        }
#endif
#if defined(VPT_BEDROCK_MATERIALS) && VPT_BEDROCK_MATERIALS != 0
        if (maps.rawMer >= 0) { mer = textureLod(textures[nonuniformEXT(maps.rawMer)], uv, min(lod, 2.0)); }
#endif
        // Cut-out and see-through textures keep the texel that was met: averaged, they thin out with the distance.
        texel = textureLod(textures[nonuniformEXT(m0.textureID)], uv,
                           s.mode == ALPHA_MODE_OPAQUE || s.mode == ALPHA_MODE_CUTOUT ? lod : 0.0);
    }
    if (s.group == PHONE_GROUP_TEXT) {
        s.alpha = resolveTextCoverage(texel, textured, colour.a, s.mode);
        texel = resolveTextTextureColor(texel, textured, s.mode);
    } else {
        s.alpha = s.mode == ALPHA_MODE_OPAQUE || s.mode == ALPHA_MODE_CUTOUT ? 1.0 : clamp(texel.a * colour.a, 0.0, 1.0);
        if (radianteIsGlass(s.flags) || radianteIsBlend(s.flags)) { s.alpha = clamp(texel.a * colour.a, 0.0, 1.0); }
        if (s.mode == ALPHA_MODE_DECAL) { s.alpha = decalAlpha(s.alpha, texel.rgb); }
    }

    s.colour = colour.rgb;
    s.stored = texel.rgb * colour.rgb;
    s.tint = vptSurfaceColour(s.stored);
#if PHONE_IN_FULL
    if (hasOverlay(s.flags)) {
        s.tint = mixOverlay(s.tint, texelFetch(textures[nonuniformEXT(worldUBO.overlayTextureID)], m0.overlayUV, 0));
    }
    if (hasGlint(s.flags)) {
        vec2 glintUV = hit.bary.x * m0.glintUV + hit.bary.y * m1.glintUV + hit.bary.z * m2.glintUV;
        glintUV = (worldUBO.textureMat * vec4(glintUV, 0.0, 1.0)).xy;
        vec3 glint = textureLod(textures[nonuniformEXT(m0.glintTexture)], glintUV, 0.0).rgb;
        s.tint += glint * glint * GLINT_STRENGTH;
    }
#endif

    s.mat = convertLabPBRMaterial(vec4(s.tint, 1.0), specular, normalMap);
    if (mer.a > 0.5 / 255.0) {
        // A Bedrock pack's own map: see sampleSurfaceState.
        s.mat.metallic = mer.r;
        s.mat.roughness = mer.b;
        s.mat.albedo = s.tint;
        s.mat.f0 = mix(vec3(0.04), s.tint, mer.r);
        int storedEmission = int(round(specular.a * 255.0));
        float converted = storedEmission == 255 ? 0.0 : float(storedEmission) / 1020.0;
        s.mat.emission = max(mer.g * mer.g, converted * converted);
    } else {
#if defined(VPT_EMISSION_MODEL) && VPT_EMISSION_MODEL != 0
        s.mat.emission = sqrt(max(s.mat.emission, 0.0));
#endif
        s.mat.emission *= 14.0 * VPT_DIRECT_LIGHT_STRENGTH / VPT_BEDROCK_SEEN_EMISSION;
    }
    if (radianteIsUnlit(s.flags)) { s.mat.emission = 0.0; }
    if (worldUBO.skyType == 0) { s.mat.emission *= NETHER_GLOW_SCALE; }
    if (radianteIsLava(s.flags)) {
        shapeLava(s.mat.albedo, s.mat.f0, s.tint, s.mat.emission);
    } else if (s.mat.emission > 0.0) {
        s.mat.albedo *= GLOW_LIT_SHARE;
        s.mat.f0 *= GLOW_LIT_SHARE;
    }

#if PHONE_IN_FULL
    if (mapped && !radianteIsGlass(s.flags)) {
        vec3 tangent = phoneNormalize(dPdu - s.face * dot(s.face, dPdu), vec3(1.0, 0.0, 0.0));
        vec3 bitangent = phoneNormalize(dPdv - s.face * dot(s.face, dPdv), cross(s.face, tangent));
        vec3 leaning = phoneNormalize(tangent * s.mat.normal.x + bitangent * s.mat.normal.y + s.face * s.mat.normal.z, s.face);
        // Never turned away from the eye: shaded from behind it would come out black.
        float facing = dot(leaning, -direction);
        s.normal = facing < 0.1 ? phoneNormalize(leaning - direction * (0.1 - facing), s.face) : leaning;
    }
#endif
    if (phoneIsPortal(s.group)) {
        // Nothing lights it: it shows what is behind it (common/end_portal.glsl).
        s.tint = s.mat.albedo = s.mat.f0 = vec3(0.0);
        s.mat.emission = s.mat.metallic = 0.0;
        s.vertexGlow = 2.0 * VPT_OWN_COLOURS_MARK;
    }
    // Small plants are lit as if they faced half way up (pt/pt_shade_default.glsl).
    if (radianteIsPlant(s.flags)) {
        float lift = direction.y > 0.0 ? min(0.75, max(dot(s.face, -direction) - 0.1, 0.0) / direction.y) : 0.75;
        s.normal = normalize(s.face + vec3(0.0, lift, 0.0));
        s.face = s.normal;
    }
    return s;
}

// ---- The surface the pixel shows, as world/phone/surface.comp leaves it to the passes that light it

const uint PHONE_KEPT_LEAVES = 1u;
const uint PHONE_KEPT_PLANT = 2u;
const uint PHONE_KEPT_LAVA = 4u;
const uint PHONE_KEPT_SOLID = 8u;   // no holes in its texture
const uint PHONE_KEPT_TINTED = 16u; // coloured by the biome: grass, earth, leaves
const uint PHONE_KEPT_MOB = 32u;
const uint PHONE_KEPT_LAMP = 64u;   // the glowing part of a model (vptIsModelGlow)

#ifndef PHONE_STATE_READ
void phoneStoreSurface(ivec2 pixel, PhoneSurface s) {
    uint kept = (radianteIsLeaves(s.flags) ? PHONE_KEPT_LEAVES : 0u) | (radianteIsPlant(s.flags) ? PHONE_KEPT_PLANT : 0u) |
                (radianteIsLava(s.flags) ? PHONE_KEPT_LAVA : 0u) | (s.mode == ALPHA_MODE_OPAQUE ? PHONE_KEPT_SOLID : 0u) |
                (any(lessThan(s.colour, vec3(0.98))) ? PHONE_KEPT_TINTED : 0u) | (hasOverlay(s.flags) ? PHONE_KEPT_MOB : 0u) |
                (vptIsModelGlow(s.vertexGlow) ? PHONE_KEPT_LAMP : 0u);
    float f0 = s.mat.metallic > 0.5 ? 0.0 : max(s.mat.f0.r, max(s.mat.f0.g, s.mat.f0.b));
    imageStore(phoneStateImage, ivec3(pixel, PHONE_SURFACE), uvec4(floatBitsToUint(s.position), phonePackNormal(s.face)));
    // Colours by their roots: in even steps the dark ones would come out in bands.
    imageStore(phoneStateImage, ivec3(pixel, PHONE_MATERIAL),
               uvec4(phonePackNormal(s.normal), packUnorm4x8(vec4(sqrt(clamp(s.mat.albedo, 0.0, 1.0)), s.mat.metallic)),
                     packUnorm4x8(vec4(f0, s.mat.roughness, s.light)),
                     packUnorm4x8(vec4(clamp(s.mat.emission, 0.0, 1.0), 0.0, 0.0, 0.0)) | (kept << 8u)));
}
#endif

PhoneSurface phoneLoadSurface(ivec2 pixel) {
    uvec4 place = imageLoad(phoneStateImage, ivec3(pixel, PHONE_SURFACE));
    uvec4 material = imageLoad(phoneStateImage, ivec3(pixel, PHONE_MATERIAL));
    vec4 colour = unpackUnorm4x8(material.y);
    vec4 more = unpackUnorm4x8(material.z);
    uint kept = (material.w >> 8u) & 255u;
    PhoneSurface s;
    s.position = uintBitsToFloat(place.xyz);
    s.face = phoneUnpackNormal(place.w);
    s.normal = phoneUnpackNormal(material.x);
    s.mat.albedo = colour.rgb * colour.rgb;
    s.mat.metallic = colour.a;
    s.mat.f0 = colour.a > 0.5 ? s.mat.albedo : vec3(more.x);
    s.mat.roughness = more.y;
    s.mat.emission = float(material.w & 255u) / 255.0;
    s.light = more.zw;
    s.tint = s.mat.albedo;
    s.flags = ((kept & PHONE_KEPT_LEAVES) != 0u ? LEAVES_SURFACE_BIT : 0u) |
              ((kept & PHONE_KEPT_PLANT) != 0u ? PLANT_SURFACE_BIT : 0u) |
              ((kept & PHONE_KEPT_LAVA) != 0u ? LAVA_SURFACE_BIT : 0u) |
              ((kept & PHONE_KEPT_MOB) != 0u ? USE_OVERLAY_BIT : 0u);
    s.mode = (kept & PHONE_KEPT_SOLID) != 0u ? ALPHA_MODE_OPAQUE : ALPHA_MODE_CUTOUT;
    s.colour = vec3((kept & PHONE_KEPT_TINTED) != 0u ? 0.5 : 1.0);
    s.vertexGlow = (kept & PHONE_KEPT_LAMP) != 0u ? 2.0 * VPT_MODEL_GLOW_MARK : 0.0;
    return s;
}

// Where the point of a hit was last frame, relative to this frame's camera's place then; false for what never moved.
bool phonePrevious(PhoneHit hit, out vec3 position) {
    uint64_t positions = lastPositionBufferAddrs.addrs[hit.geometry];
    uint64_t indices = lastIndexBufferAddrs.addrs[hit.geometry];
    if (positions == 0ul || indices == 0ul) { return false; }
    IndexBuffer index = IndexBuffer(indices);
    PositionBuffer vertices = PositionBuffer(positions);
    uint first = 3u * hit.primitive;
    vec3 local = hit.bary.x * vertices.vertices[index.indices[first]].pos +
                 hit.bary.y * vertices.vertices[index.indices[first + 1u]].pos +
                 hit.bary.z * vertices.vertices[index.indices[first + 2u]].pos;
    position = (lastObjToWorldMats.mat[hit.instance] * vec4(local, 1.0)).xyz;
    return true;
}

#endif // VPT_PHONE_SURFACE_GLSL
