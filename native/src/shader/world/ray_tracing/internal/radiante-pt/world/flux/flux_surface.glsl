#ifndef VPT_FLUX_SURFACE_GLSL
#define VPT_FLUX_SURFACE_GLSL

// The surface a ray met.

// Everything the pixel's own surface shows. A ray that only gathers light or goes on through does without the relief of
// a normal map, a glint and a mob's hurt overlay.
#ifndef FLUX_IN_FULL
#    define FLUX_IN_FULL 0
#endif
// Only where it is, how it stands and what kind of surface it is: weather.comp.
#ifndef FLUX_PLACE_ONLY
#    define FLUX_PLACE_ONLY 0
#endif
// The surface may be water, seen by the camera: every other ray passes its faces by.
#ifndef FLUX_SEES_WATER
#    define FLUX_SEES_WATER 0
#endif

vec3 fluxNormalize(vec3 direction, vec3 fallback) {
    float length2 = dot(direction, direction);
    return length2 > 1e-12 ? direction * inversesqrt(length2) : fallback;
}

struct FluxSurface {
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

// Of the surface fluxPlaceSurface worked out last: its place on its texture, how large that is, and the top and the bottom edge
// of its triangle.
vec2 g_fluxUv = vec2(0.0);
vec2 g_fluxTexels = vec2(1.0);
vec2 g_fluxEdges = vec2(0.0);
// Whether a Bedrock pack made its material, and so painted its colour for Bedrock.
bool g_fluxAuthored = false;
// And of the one loaded (fluxLoadSurface), whether its own relief stands in the sun.
bool g_fluxShaded = false;

// What carve.comp found of a surface a height map carves: where on the texture the view meets it, its normal, and whether its
// own relief stands in the sun.
struct FluxCarved {
    bool met;
    float t; // how much further along the ray than the face
    vec2 uv;
    vec3 normal;
    bool shaded;
};
FluxCarved g_carved = FluxCarved(false, 0.0, vec2(0.0), vec3(0.0), false);
const uint FLUX_NOT_CARVED = 0xFFFFFFFFu;

#include "world/flux/flux_hooks.glsl"
#if FLUX_IN_FULL
#    include "world/flux/flux_weather.glsl"
#    include "pt/pt_reflection_normal.glsl"
vec3 g_frontNormal = vec3(0.0, 1.0, 0.0);
float g_textureLodUnclamped = 0.0;
#    include "common/bedrock_height_normal.glsl"
#endif
#if FLUX_SEES_WATER
#    include "world/flux/flux_water.glsl"
#endif

// How an instance stands and where, relative to the camera.
mat4 fluxTransform(uint instance) {
    uint first = entityTransforms.firstEntity.x;
    return instance < first ? lastObjToWorldMats.mat[instance] : entityTransforms.objectToWorld[instance - first];
}

// How much snow lies on what this instance is, 0 to 1 (EntitySnow on the Java side); below 0 what stands in the world as a
// block and takes the snow of one: a chest, a bed, a sign.
float fluxSnowOf(uint instance) {
    uint first = entityTransforms.firstEntity.x;
    return instance < first ? 0.0 : entityTransforms.objectToWorld[instance - first][0][3];
}

// What a triangle's corners say, blended where it is met; what is the same all over it, from the first. As loadTriangleMaterial
// reads them (util/vertex.glsl), without the three written out.
struct FluxCorners {
    vec2 uv[3];
    vec4 colour;
    float glow;
    vec3 emissionTint;
    vec2 light;
    vec2 glintUV;
    ivec2 overlayUV;
    uint textures; // the texture's number, the glint's above it
    uint flags;
};
FluxCorners fluxCorners(uint geometry, uvec3 corners, vec3 bary) {
    FluxCorners all_;
    all_.colour = vec4(0.0);
    all_.glow = 0.0;
    all_.emissionTint = vec3(0.0);
    all_.light = all_.glintUV = vec2(0.0);
    GpuAddress address = materialBufferAddrs.addrs[geometry];
    bool compact = isCompactAddress(address);
    [[dont_unroll]] for (int k = 2; k >= 0; k--) {
        PackedMaterialVertex p;
        if (compact) {
            CompactWords words = CompactWords(untagAddress(address));
            uint base = 5u + corners[k] * 5u;
            p.textures = words.w[0];
            p.overlay = words.w[1];
            p.glintUV = words.w[2];
            p.albedoEmission = uintBitsToFloat(words.w[3]);
            p.packedData = words.w[4];
            p.color = words.w[base + 1u];
            p.u = uintBitsToFloat(words.w[base + 2u]);
            p.v = uintBitsToFloat(words.w[base + 3u]);
            p.light = words.w[base + 4u];
        } else {
            p = MaterialBuffer(address).vertices[corners[k]];
        }
        // A glow of its own takes the upper bytes of the light and of the overlay's place (unpackMaterialVertex).
        bool own = (p.packedData & EMISSION_OVERRIDE_BIT) != 0u;
        uint rgb = ((p.light >> 8u) & 255u) | ((p.light >> 24u) << 8u) | (((p.overlay >> 8u) & 255u) << 16u) |
                   ((p.overlay >> 24u) << 24u);
        all_.uv[k] = vec2(p.u, p.v);
        all_.colour += bary[k] * unpackUnorm4x8(p.color);
        all_.glow += bary[k] * p.albedoEmission;
        all_.emissionTint += bary[k] * (own ? vec3(rgb & 511u, (rgb >> 9u) & 511u, (rgb >> 18u) & 511u) *
                                                  exp2(float(rgb >> 27u) - 24.0) :
                                              vec3(1.0));
        all_.light += bary[k] * vec2(p.light & (own ? 255u : 65535u), (p.light >> 16u) & (own ? 255u : 65535u));
        all_.glintUV += bary[k] * unpackHalf2x16(p.glintUV);
        all_.overlayUV = own ? ivec2(int(p.overlay & 255u), int((p.overlay >> 16u) & 255u)) :
                               ivec2(int(p.overlay << 16u) >> 16, int(p.overlay) >> 16);
        all_.textures = p.textures;
        all_.flags = p.packedData;
    }
    if (!hasColorLayer(all_.flags)) { all_.colour = vec4(1.0); }
    return all_;
}

FluxSurface fluxPlaceSurface(FluxHit hit, vec3 direction, float coneRadius) {
    uint i0, i1, i2;
    PositionVertex p0, p1, p2;
    loadTriangleIndices(hit.geometry, hit.primitive, i0, i1, i2);
    loadTrianglePositions(hit.geometry, i0, i1, i2, p0, p1, p2);
    FluxCorners corners = fluxCorners(hit.geometry, uvec3(i0, i1, i2), hit.bary);
    uint textureID = corners.textures & 0xFFFFu;

    FluxSurface s;
    mat4 stands = fluxTransform(hit.instance);
    // On the triangle itself, not along the ray: that one is written down with too few digits for the rays that leave from
    // here not to meet the surface they start on.
    s.position = (stands * vec4(hit.bary.x * p0.pos + hit.bary.y * p1.pos + hit.bary.z * p2.pos, 1.0)).xyz;
    s.flags = corners.flags;
    float lying = fluxSnowOf(hit.instance);
    if (lying < 0.0) { s.flags &= ~USE_OVERLAY_BIT; }
    s.mode = getAlphaMode(s.flags);
    s.group = hitGroups.groups[hit.geometry];
    s.vertexGlow = corners.glow;
    s.emissionTint = corners.emissionTint;
    // 0 to 240, sixteen to a level.
    s.light = clamp(corners.light / 240.0, 0.0, 1.0);

    // The edges turned first and crossed after: right under any scale, too.
    vec3 edge1 = mat3(stands) * (p1.pos - p0.pos);
    vec3 edge2 = mat3(stands) * (p2.pos - p0.pos);
    vec3 wound = fluxNormalize(cross(edge1, edge2), vec3(0.0, 1.0, 0.0));
    s.behind = dot(wound, direction) > 0.0;
    s.face = s.behind ? -wound : wound;
    s.normal = s.face;
    vec3 heights = vec3((stands * vec4(p0.pos, 1.0)).y, (stands * vec4(p1.pos, 1.0)).y, (stands * vec4(p2.pos, 1.0)).y);
    g_fluxEdges = vec2(max(heights.x, max(heights.y, heights.z)), min(heights.x, min(heights.y, heights.z)));

    vec4 colour = corners.colour;
    s.colour = colour.rgb;
    g_fluxUv = hit.bary.x * corners.uv[0] + hit.bary.y * corners.uv[1] + hit.bary.z * corners.uv[2];
    g_fluxTexels = hasTexture(s.flags) ? vec2(textureSize(textures[nonuniformEXT(textureID)], 0)) : vec2(1.0);
#if !FLUX_PLACE_ONLY
    // Frost on glass is a cut-out over it, and its vertex glow the rank it shows from (fluxStops), not a glow.
    if (s.mode == ALPHA_MODE_GLASS_FROST) {
        s.mode = ALPHA_MODE_CUTOUT;
        s.vertexGlow = 0.0;
    }
    vec3 wall = s.face;
    vec4 texel = vec4(1.0);
    vec4 specular = vec4(0.0);
    vec4 normalMap = vec4(0.5, 0.5, 1.0, 1.0);
    vec4 mer = vec4(0.0);
    vec3 dPdu = edge1;
    vec3 dPdv = edge2;
    bool textured = hasTexture(s.flags);
    bool mapped = false;
    if (textured) {
        vec2 uv = g_fluxUv;
        // The face's own picture.
        vec2 least = min(corners.uv[0], min(corners.uv[1], corners.uv[2]));
        vec2 most = max(corners.uv[0], max(corners.uv[1], corners.uv[2]));
        computedposduDv(vec3(0.0), edge1, edge2, corners.uv[0], corners.uv[1], corners.uv[2], dPdu, dPdv);
        if (radianteIsGlass(s.flags) && !radianteIsHeld(s.flags)) {
            // Its frames only where it ends (common/seamless_glass.glsl), and half a texel inside its own picture.
            vec2 half_ = 0.5 / g_fluxTexels;
            uv = seamlessGlassUniform(s.flags) ?
                     seamlessGlassUniformUV(corners.uv[0], corners.uv[1], corners.uv[2]) :
                     seamlessGlassUV(uv, hit.bary.x * p0.pos + hit.bary.y * p1.pos + hit.bary.z * p2.pos, dPdu, dPdv, s.flags);
            uv = clamp(uv, least + half_, max(most - half_, least + half_));
        }
#if FLUX_IN_FULL
        if (g_carved.met) {
            // The light meets it on the face over the place carved out, and the rays to it leave from there.
            s.position += (direction - s.face * dot(direction, s.face)) * g_carved.t;
            uv = g_carved.uv;
            wall = g_carved.normal;
        }
#endif
        g_fluxUv = uv;
        float lod = lodWithCone(textures[nonuniformEXT(textureID)], uv, coneRadius, dPdu, dPdv);
        TextureMapEntry maps = mapping.entries[textureID];
        if (maps.specular >= 0) {
            // At full detail, its glow above all: see sampleSurfaceState.
            specular = textureLod(textures[nonuniformEXT(maps.specular)], uv, 0.0);
            if (specular.a > 0.5 / 255.0 && specular.a < 254.5 / 255.0) { lod = 0.0; }
        }
#if FLUX_IN_FULL
        if (maps.normal >= 0) {
            normalMap = samplePBRTexture(textures[nonuniformEXT(maps.normal)], uv, least, most, min(lod, 2.0), VPT_PBR_SAMPLING_MODE);
            mapped = true;
        }
#endif
#if defined(VPT_BEDROCK_MATERIALS) && VPT_BEDROCK_MATERIALS != 0
        if (maps.rawMer >= 0) {
#    if FLUX_IN_FULL
            mer = samplePBRTexture(textures[nonuniformEXT(maps.rawMer)], uv, least, most, min(lod, 2.0), VPT_PBR_SAMPLING_MODE);
#    else
            mer = textureLod(textures[nonuniformEXT(maps.rawMer)], uv, min(lod, 2.0));
#    endif
            g_fluxAuthored = mer.a > 0.5 / 255.0;
        }
#endif
        // Cut-out and see-through textures keep the texel that was met: averaged, they thin out with the distance.
        texel = textureLod(textures[nonuniformEXT(textureID)], uv,
                           s.mode == ALPHA_MODE_OPAQUE || s.mode == ALPHA_MODE_CUTOUT ? lod : 0.0);
    }
    if (s.group == FLUX_GROUP_TEXT) {
        s.alpha = resolveTextCoverage(texel, textured, colour.a, s.mode);
        texel = resolveTextTextureColor(texel, textured, s.mode);
    } else {
        s.alpha = s.mode == ALPHA_MODE_OPAQUE || s.mode == ALPHA_MODE_CUTOUT ? 1.0 : clamp(texel.a * colour.a, 0.0, 1.0);
        if (radianteIsGlass(s.flags) || radianteIsBlend(s.flags)) { s.alpha = clamp(texel.a * colour.a, 0.0, 1.0); }
        if (s.mode == ALPHA_MODE_DECAL) { s.alpha = decalAlpha(s.alpha, texel.rgb); }
    }

    s.stored = texel.rgb * colour.rgb;
    s.tint = vptSurfaceColour(s.stored);
#if FLUX_IN_FULL
    if (hasOverlay(s.flags)) {
        s.tint = mixOverlay(s.tint, texelFetch(textures[nonuniformEXT(worldUBO.overlayTextureID)], corners.overlayUV, 0));
    }
    if (hasGlint(s.flags)) {
        vec2 glintUV = corners.glintUV;
        glintUV = (worldUBO.textureMat * vec4(glintUV, 0.0, 1.0)).xy;
        vec3 glint = textureLod(textures[nonuniformEXT(corners.textures >> 16u)], glintUV, 0.0).rgb;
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

#if FLUX_IN_FULL
    // The walls of what a height map carves (carve.comp) have no relief of their own. The face stays the block's in any case:
    // the rays that leave the surface leave from there.
    s.normal = wall;
    if (mapped && !radianteIsGlass(s.flags) && dot(wall, s.face) > 0.5) {
        vec3 tangent = fluxNormalize(dPdu - wall * dot(wall, dPdu), vec3(1.0, 0.0, 0.0));
        vec3 bitangent = fluxNormalize(dPdv - wall * dot(wall, dPdv), cross(wall, tangent));
        vec3 leaning = fluxNormalize(tangent * s.mat.normal.x + bitangent * s.mat.normal.y + wall * s.mat.normal.z, wall);
        // Never turned away from the eye: shaded from behind it would come out black.
        float facing = dot(leaning, -direction);
        s.normal = facing < 0.1 ? fluxNormalize(leaning - direction * (0.1 - facing), s.face) : leaning;
        s.normal = keepReflectionOutOfFace(s.normal, s.face, -direction);
    }
    // A Bedrock pack's height map is shaded as Bedrock RTX does, flat texels with a narrow slope at their edges: by the smooth
    // map the converter makes of it whole texels leaned, and every joint of a floor was drawn in black and white.
    if (textured && !radianteIsGlass(s.flags) && !radianteIsWater(s.flags) && dot(wall, s.face) > 0.5 &&
        mapping.entries[textureID].rawMer >= 0) {
        g_frontNormal = wound;
        vec2 around = coneRadius / max(vec2(length(dPdu), length(dPdv)), vec2(1e-6)) * g_fluxTexels;
        g_textureLodUnclamped = log2(max(max(around.x, around.y), 1e-6));
        vec3 bevelled;
        if (bedrockHeightMapNormal(mapping.entries[textureID].rawMer, g_fluxUv, min(corners.uv[0], min(corners.uv[1], corners.uv[2])),
                                   max(corners.uv[0], max(corners.uv[1], corners.uv[2])), dPdu, dPdv, s.face, -direction, bevelled)) {
            s.normal = bevelled;
        }
    }
    fluxLayWeather(s, direction, coneRadius);
    if (lying > 0.0) { fluxSnowOnBody(s, lying); }
#endif
    if (fluxIsPortal(s.group)) {
        // Nothing lights it: it shows what is behind it (common/end_portal.glsl).
        s.tint = s.mat.albedo = s.mat.f0 = vec3(0.0);
        s.mat.emission = s.mat.metallic = 0.0;
        s.vertexGlow = 2.0 * VPT_OWN_COLOURS_MARK;
    }
    // Small plants are lit as if they faced half way up.
    if (radianteIsPlant(s.flags)) {
        float lift = direction.y > 0.0 ? min(0.75, max(dot(s.face, -direction) - 0.1, 0.0) / direction.y) : 0.75;
        s.normal = normalize(s.face + vec3(0.0, lift, 0.0));
        s.face = s.normal;
    }
#if FLUX_SEES_WATER
    float wave = 0.0;
    if (radianteIsWater(s.flags)) { wave = fluxShapeWater(s, direction, coneRadius); }
#endif
#if !defined(RADIANTE_HOOK_SURFACE_DEFAULT) || (FLUX_SEES_WATER && !defined(RADIANTE_HOOK_WATER_SURFACE_DEFAULT))
    g_fluxOpen = s.face.y > 0.5 ? smoothstep(0.86, 1.0, s.light.y) * clamp(1.0 - skyUBO.biomeClimate.z - skyUBO.biomeClimate.w, 0.0, 1.0) : 0.0;
    mainRay.direction = g_hit.rayDir = direction;
    mainRay.coneWidth = coneRadius;
    mainRay.coneSpread = 0.0;
    g_hit.rayOrigin = s.position - direction * hit.t;
    g_hit.hitT = hit.t;
    g_hit.packedData = s.flags;
    g_hit.planeHitWorldPos = s.position;
    g_hookHasTexel = textured;
    g_hookTexelSize = g_fluxTexels;
    g_hookPlaneUv = g_fluxUv;
    g_hookPlanePos = s.position;
    g_hookDPdu = dPdu;
    g_hookDPdv = dPdv;
    g_hookViewDir = -direction;
    g_hookChangesEveryFrame = false;
    SampledSurface surface = fluxSampled(s);
    surface.specularValue = specular;
    surface.normalValue = normalMap;
    surface.authoredMer = mer.a > 0.5 / 255.0;
#    if FLUX_SEES_WATER && !defined(RADIANTE_HOOK_WATER_SURFACE_DEFAULT)
    if (radianteIsWater(s.flags)) { hookWaterSurface(surface, surface.worldPos + vec3(worldUBO.cameraPos.xyz), wave); }
#    endif
#    ifndef RADIANTE_HOOK_SURFACE_DEFAULT
    hookSurface(surface, s.flags, FLUX_BOUNCE);
#    endif
    fluxTakeSampled(surface, s);
#endif
#endif // !FLUX_PLACE_ONLY
    return s;
}

// ---- The surface the pixel shows, as world/flux/surface.comp leaves it to the passes that light it

const uint FLUX_KEPT_LEAVES = 1u;
const uint FLUX_KEPT_PLANT = 2u;
const uint FLUX_KEPT_LAVA = 4u;
const uint FLUX_KEPT_SOLID = 8u;   // no holes in its texture
const uint FLUX_KEPT_TINTED = 16u; // coloured by the biome: grass, earth, leaves
const uint FLUX_KEPT_MOB = 32u;
const uint FLUX_KEPT_LAMP = 64u;   // the glowing part of a model (vptIsModelGlow)
const uint FLUX_KEPT_FROST = 128u; // ice and snow, which light shines into
const uint FLUX_KEPT_SHADED = 256u; // carved, and its own relief stands in the sun (carve.comp)

// How far a pack moves the shadow rays along the face (hooks/ray_origins.glsl), in the fourteen bits that are left; no more
// than an eighth of a block, half of the largest texel there is. Without such a pack they hold how much light the material
// lets through from behind.
const float FLUX_MOST_MOVED = 0.125;
void fluxFaceAxes(vec3 face, out vec3 along, out vec3 across) {
    along = normalize(cross(face, abs(face.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0)));
    across = cross(face, along);
}

#ifndef FLUX_STATE_READ
void fluxStoreSurface(ivec2 pixel, FluxSurface s) {
    uint kept = (radianteIsLeaves(s.flags) ? FLUX_KEPT_LEAVES : 0u) | (radianteIsPlant(s.flags) ? FLUX_KEPT_PLANT : 0u) |
                (radianteIsLava(s.flags) ? FLUX_KEPT_LAVA : 0u) | (s.mode == ALPHA_MODE_OPAQUE ? FLUX_KEPT_SOLID : 0u) |
                (any(lessThan(s.colour, vec3(0.98))) ? FLUX_KEPT_TINTED : 0u) | (hasOverlay(s.flags) ? FLUX_KEPT_MOB : 0u) |
                (vptIsModelGlow(s.vertexGlow) ? FLUX_KEPT_LAMP : 0u) | (radianteIsFrost(s.flags) ? FLUX_KEPT_FROST : 0u);
#if FLUX_IN_FULL
    if (g_carved.met && g_carved.shaded) { kept |= FLUX_KEPT_SHADED; }
#endif
#ifdef RADIANTE_HOOK_RAY_ORIGINS_DEFAULT
    uint more = uint(clamp(s.mat.subSurface, 0.0, 1.0) * 255.0 + 0.5);
#else
    vec3 along, across, offset = hookShadowOffset();
    fluxFaceAxes(s.face, along, across);
    ivec2 moved = ivec2(round(clamp(vec2(dot(offset, along), dot(offset, across)) / FLUX_MOST_MOVED, -1.0, 1.0) * 63.0)) + 64;
    uint more = uint(moved.x) | (uint(moved.y) << 7u);
#endif
    // A Bedrock pack's metal may be metal in part: the rest of it reflects as stone does (fluxLoadSurface).
    float f0 = s.mat.metallic > 0.0 ? 0.04 : max(s.mat.f0.r, max(s.mat.f0.g, s.mat.f0.b));
    imageStore(fluxStateImage, ivec3(pixel, FLUX_SURFACE), uvec4(floatBitsToUint(s.position), fluxPackNormal(s.face)));
    // Colours by their roots: in even steps the dark ones would come out in bands.
    imageStore(fluxStateImage, ivec3(pixel, FLUX_MATERIAL),
               uvec4(fluxPackNormal(s.normal), packUnorm4x8(vec4(sqrt(clamp(s.mat.albedo, 0.0, 1.0)), s.mat.metallic)),
                     packUnorm4x8(vec4(f0, s.mat.roughness, s.light)),
                     packUnorm4x8(vec4(clamp(s.mat.emission, 0.0, 1.0), 0.0, 0.0, 0.0)) | (kept << 8u) | (more << 18u)));
}
#endif

FluxSurface fluxLoadSurface(ivec2 pixel) {
    uvec4 place = imageLoad(fluxStateImage, ivec3(pixel, FLUX_SURFACE));
    uvec4 material = imageLoad(fluxStateImage, ivec3(pixel, FLUX_MATERIAL));
    vec4 colour = unpackUnorm4x8(material.y);
    vec4 more = unpackUnorm4x8(material.z);
    uint kept = (material.w >> 8u) & 1023u;
    FluxSurface s;
    s.position = uintBitsToFloat(place.xyz);
    s.face = fluxUnpackNormal(place.w);
    s.normal = fluxUnpackNormal(material.x);
    s.mat.albedo = colour.rgb * colour.rgb;
    s.mat.metallic = colour.a;
    s.mat.f0 = mix(vec3(more.x), s.mat.albedo, colour.a);
    s.mat.roughness = more.y;
    s.mat.emission = float(material.w & 255u) / 255.0;
    s.mat.transmission = 0.0;
    s.mat.ior = 1.5;
    s.mat.normal = vec3(0.0, 0.0, 1.0);
    s.mat.ao = s.mat.height = 1.0;
    s.alpha = 1.0;
#ifdef RADIANTE_HOOK_RAY_ORIGINS_DEFAULT
    s.mat.subSurface = float((material.w >> 18u) & 255u) / 255.0;
#else
    s.mat.subSurface = 0.0;
    vec3 along, across;
    fluxFaceAxes(s.face, along, across);
    vec2 moved = (vec2((material.w >> 18u) & 127u, material.w >> 25u) - 64.0) * (FLUX_MOST_MOVED / 63.0);
    g_fluxShadowOffset = along * moved.x + across * moved.y;
#endif
    s.light = more.zw;
    s.tint = s.mat.albedo;
    s.flags = ((kept & FLUX_KEPT_LEAVES) != 0u ? LEAVES_SURFACE_BIT : 0u) |
              ((kept & FLUX_KEPT_PLANT) != 0u ? PLANT_SURFACE_BIT : 0u) |
              ((kept & FLUX_KEPT_LAVA) != 0u ? LAVA_SURFACE_BIT : 0u) |
              ((kept & FLUX_KEPT_FROST) != 0u ? FROST_SURFACE_BIT : 0u) |
              ((kept & FLUX_KEPT_MOB) != 0u ? USE_OVERLAY_BIT : 0u);
    s.mode = (kept & FLUX_KEPT_SOLID) != 0u ? ALPHA_MODE_OPAQUE : ALPHA_MODE_CUTOUT;
    s.colour = vec3((kept & FLUX_KEPT_TINTED) != 0u ? 0.5 : 1.0);
    g_fluxShaded = (kept & FLUX_KEPT_SHADED) != 0u;
    s.vertexGlow = (kept & FLUX_KEPT_LAMP) != 0u ? 2.0 * VPT_MODEL_GLOW_MARK : 0.0;
    return s;
}

// Where the point of a hit was last frame, relative to this frame's camera's place then; false for what never moved.
bool fluxPrevious(FluxHit hit, out vec3 position) {
    GpuAddress positions = lastPositionBufferAddrs.addrs[hit.geometry];
    GpuAddress indices = lastIndexBufferAddrs.addrs[hit.geometry];
    if (isNoAddress(positions) || isNoAddress(indices)) { return false; }
    IndexBuffer index = IndexBuffer(indices);
    PositionBuffer vertices = PositionBuffer(positions);
    uint first = 3u * hit.primitive;
    vec3 local = hit.bary.x * vertices.vertices[index.indices[first]].pos +
                 hit.bary.y * vertices.vertices[index.indices[first + 1u]].pos +
                 hit.bary.z * vertices.vertices[index.indices[first + 2u]].pos;
    position = (lastObjToWorldMats.mat[hit.instance] * vec4(local, 1.0)).xyz;
    return true;
}

#endif // VPT_FLUX_SURFACE_GLSL
