#ifndef VPT_FLUX_TRACE_GLSL
#define VPT_FLUX_TRACE_GLSL

// Tracing a ray: which surfaces stop it, and what is written down of the one that did.

// What the view went through so far (FLUX_IN_BOAT, FLUX_PAST_GLASS).
uint g_viewFlags = 0u;
// Where the water a ray starts in ends: at the nearest of the faces of water it does not stop at.
float g_waterEnds = INF_DISTANCE;
// And which face that is: its geometry and its triangle (flux_caustics.glsl).
uvec2 g_waterFace = uvec2(0u);

#ifndef VPT_WATER_LIGHT_DEPTH
#    define VPT_WATER_LIGHT_DEPTH 3.0
#endif

// How far the frost on glass has grown where a ray meets it, as a pack's hooks/glass_frost.glsl has it. That is written for
// the hit shaders: the place of the hit is told by the ray.
vec3 g_frostAt = vec3(0.0);
#define gl_WorldRayOriginEXT g_frostAt
#define gl_WorldRayDirectionEXT vec3(0.0)
#define gl_HitTEXT 0.0
#include "common/glass_frost.glsl"
#include "common/water_light.glsl"
#undef gl_WorldRayOriginEXT
#undef gl_WorldRayDirectionEXT
#undef gl_HitTEXT
#include "common/lod_coverage.glsl"

// What is left of a lamp's or the sun's light at a place under water, after a ray to it that climbs `rise` a block. The
// sun's is taken all along its way through the water; of a lamp's, the first blocks of water over the place (Water Light
// Depth) count in full and those above them half (waterSurfaceLight in world/shadow.rahit).
vec3 fluxThroughWater(float rise, uint water, bool sun) {
    if (g_waterEnds >= INF_DISTANCE) { return vec3(1.0); }
    float depth = sun ? g_waterEnds : g_waterEnds * max(rise, 0.01);
    if (skyUBO.waterExtinction.w > 0.5) {
        if (!sun) {
            float full = float(VPT_WATER_LIGHT_DEPTH);
            depth = min(depth, full) + max(depth - full, 0.0) * 0.5;
        }
        return exp(-waterLightExtinction() * depth);
    }
    return exp(-(vec3(1.0) - unpackUnorm4x8(water).rgb) * (depth * 0.22));
}

// The part of a triangle the question below needs: a third of what the shading reads, asked for every leaf and blade
// of grass a ray comes near.
void fluxCoverage(uint geometry, uint primitive, vec3 bary, out uint flags, out uint textureID, out vec2 uv,
                   out vec4 colour) {
    uint i0, i1, i2;
    loadTriangleIndices(geometry, primitive, i0, i1, i2);
    GpuAddress address = materialBufferAddrs.addrs[geometry];
    uvec3 colours;
    vec2 uv0, uv1, uv2;
    if (isCompactAddress(address)) {
        // As loadTriangleMaterial reads it (util/vertex.glsl).
        CompactWords words = CompactWords(untagAddress(address));
        textureID = words.w[0] & 0xFFFFu;
        flags = words.w[4];
        uvec3 at = 5u + uvec3(i0, i1, i2) * 5u;
        colours = uvec3(words.w[at.x + 1u], words.w[at.y + 1u], words.w[at.z + 1u]);
        uv0 = uintBitsToFloat(uvec2(words.w[at.x + 2u], words.w[at.x + 3u]));
        uv1 = uintBitsToFloat(uvec2(words.w[at.y + 2u], words.w[at.y + 3u]));
        uv2 = uintBitsToFloat(uvec2(words.w[at.z + 2u], words.w[at.z + 3u]));
    } else {
        MaterialBuffer material = MaterialBuffer(address);
        textureID = material.vertices[i0].textures & 0xFFFFu;
        flags = material.vertices[i0].packedData;
        colours = uvec3(material.vertices[i0].color, material.vertices[i1].color, material.vertices[i2].color);
        uv0 = vec2(material.vertices[i0].u, material.vertices[i0].v);
        uv1 = vec2(material.vertices[i1].u, material.vertices[i1].v);
        uv2 = vec2(material.vertices[i2].u, material.vertices[i2].v);
    }
    uv = bary.x * uv0 + bary.y * uv1 + bary.z * uv2;
    // The clear middle of a block of glass, all over it (common/seamless_glass.glsl).
    if (radianteIsGlass(flags) && !radianteIsHeld(flags) && seamlessGlassUniform(flags)) { uv = seamlessGlassUniformUV(uv0, uv1, uv2); }
    colour = hasColorLayer(flags) ? bary.x * unpackUnorm4x8(colours.x) + bary.y * unpackUnorm4x8(colours.y) +
                                        bary.z * unpackUnorm4x8(colours.z) :
                                    vec4(1.0);
}

// The two nearest streaks of rain or flakes of snow on a ray's way: how far off, how much of the pixel they cover, and how
// bright a flake is (0: rain).
vec3 g_fallNear = vec3(FLUX_FAR, 0.0, 0.0);
vec3 g_fallNext = vec3(FLUX_FAR, 0.0, 0.0);
float g_fallSpread = 0.0;

// Keeps one of them (weatherViewHit in world/shadow.rahit). A streak is thinner than a pixel and read over its width; its
// sheet is a block wide and as wide as its picture.
void fluxFall(uint flags, uint textureID, vec2 uv, vec4 colour, float t) {
    bool snow = radianteIsSnowfall(flags);
    if (!(snow || radianteIsRain(flags)) || t >= g_fallNext.x || abs(t - g_fallNear.x) < 1e-5) { return; }
    vec2 size = vec2(textureSize(textures[nonuniformEXT(textureID)], 0));
    vec2 apart = 0.35 * clamp(t * g_fallSpread * size.x, 1.0, 16.0) / size;
    vec4 texel = 0.25 * (textureLod(textures[nonuniformEXT(textureID)], uv - apart, 0.0) +
                         textureLod(textures[nonuniformEXT(textureID)], uv + apart, 0.0) +
                         textureLod(textures[nonuniformEXT(textureID)], uv + vec2(apart.x, -apart.y), 0.0) +
                         textureLod(textures[nonuniformEXT(textureID)], uv + vec2(-apart.x, apart.y), 0.0));
    float coverage = clamp(texel.a * colour.a, 0.0, 1.0);
    if (coverage < 0.02) { return; }
    vec3 found = vec3(t, coverage, snow ? max(dot(texel.rgb * colour.rgb, vec3(1.0 / 3.0)), 1e-3) : 0.0);
    if (t < g_fallNear.x) {
        g_fallNext = g_fallNear;
        g_fallNear = found;
    } else {
        g_fallNext = found;
    }
}

// Whether a triangle, as it is wound, is turned to the ray (`along`, in the triangle's own space).
bool fluxTowards(uint geometry, uint primitive, vec3 along) {
    uint i0, i1, i2;
    PositionVertex p0, p1, p2;
    loadTriangleIndices(geometry, primitive, i0, i1, i2);
    loadTrianglePositions(geometry, i0, i1, i2, p0, p1, p2);
    return dot(cross(p1.pos - p0.pos, p2.pos - p0.pos), along) < 0.0;
}

// From how far on a pixel of the frost on glass shows: written in its vertex glow (world/default.rahit).
float fluxFrostRank(uint geometry, uint primitive) {
    uint i0, i1, i2;
    loadTriangleIndices(geometry, primitive, i0, i1, i2);
    GpuAddress address = materialBufferAddrs.addrs[geometry];
    return isCompactAddress(address) ? uintBitsToFloat(CompactWords(untagAddress(address)).w[3]) :
                                       MaterialBuffer(address).vertices[i0].albedoEmission;
}

// The two nearest faces of coloured glass a ray that gathers light met, and their colours. It may meet one behind the surface it
// ends on, so which of them count is known only then. Without them a lamp behind stained glass lit a room as if there were none.
vec2 g_paneAt = vec2(INF_DISTANCE);
uvec2 g_paneTint = uvec2(0u);
void fluxNotePane(float t, vec3 tint) {
    uint kept = packUnorm4x8(vec4(clamp(tint, vec3(0.0), vec3(1.0)), 0.0));
    if (t < g_paneAt.x) {
        g_paneAt = vec2(t, g_paneAt.x);
        g_paneTint = uvec2(kept, g_paneTint.x);
    } else if (t < g_paneAt.y) {
        g_paneAt.y = t;
        g_paneTint.y = kept;
    }
}

// Whether a surface stops a ray. What a light's ray goes through takes its share of the light (passed).
bool fluxStops(uint kind, uint geometry, uint primitive, vec3 bary, float t, vec3 along, inout vec3 passed) {
    uint flags, textureID;
    vec2 uv;
    vec4 colour;
    fluxCoverage(geometry, primitive, bary, flags, textureID, uv, colour);
    if (kind == FLUX_FOR_FALL) {
        fluxFall(flags, textureID, uv, colour, t);
        return false;
    }
    bool view = kind == FLUX_FOR_VIEW;
    bool end = kind == FLUX_FOR_VIEW_END;
    if (radianteIsWater(flags)) {
        if (view) { return (g_viewFlags & FLUX_IN_BOAT) == 0u; }
        // Light on its way to a surface goes through water's faces as if they were not there; the water the surface lies in
        // takes its share of it.
        if (t < g_waterEnds) {
            g_waterEnds = t;
            g_waterFace = uvec2(geometry, primitive);
        }
        return false;
    }
    uint group = hitGroups.groups[geometry];
    if (group == FLUX_GROUP_CLOUDS || group == FLUX_GROUP_WATER_MASK || group == FLUX_GROUP_TRANSPARENT_ONLY) { return view; }
    uint mode = getAlphaMode(flags);
    if (mode == ALPHA_MODE_GLASS_FROST) {
        // Seen, and in the light's way, where it has grown that far.
        return fluxFrostRank(geometry, primitive) <= VPT_GLASS_FROST_GROWTH() &&
               textureLod(textures[nonuniformEXT(textureID)], uv, 0.0).a * colour.a >= CUTOUT_ALPHA_THRESHOLD;
    }
    bool glass = radianteIsGlass(flags) || radianteIsBlend(flags);
    if (mode == ALPHA_MODE_OPAQUE && !glass) { return true; }
    if (glass && end) { return false; }
    // What the camera sees goes into glass by a face turned to it; the one it comes out by is taken along there
    // (through.comp), so that a pane costs the view one of its few steps. Nor is the inner cube of a slime or honey block
    // there for it, and of an item's half-clear layer it sees the front (world/default.rahit).
    if (view && !radianteIsHeld(flags) && (glass || (mode == ALPHA_MODE_STOCHASTIC && !radianteIsThin(flags)))) {
        if (!fluxTowards(geometry, primitive, along)) {
            // But the frame of a pane is solid from within as well, and seen through the clear of the near one.
            return radianteIsGlass(flags) && !radianteIsBlend(flags) && !seamlessGlassUniform(flags) &&
                   textureLod(textures[nonuniformEXT(textureID)], uv, 0.0).a * colour.a > 0.99;
        }
        if (glass) { return !radianteIsBlend(flags) || t > 1.75 || (g_viewFlags & FLUX_PAST_GLASS) == 0u; }
    }
    if (!view && (mode == ALPHA_MODE_ADDITIVE || radianteIsRain(flags) || radianteIsSnowfall(flags) ||
                  radianteIsSplash(flags))) {
        return false;
    }
    bool textured = hasTexture(flags);
    vec4 texel = textured ? textureLod(textures[nonuniformEXT(textureID)], uv, 0.0) : vec4(1.0);
    float alpha = texel.a * colour.a;
    if (group == FLUX_GROUP_TEXT) {
        alpha = resolveTextCoverage(texel, textured, colour.a, mode);
    } else if (mode == ALPHA_MODE_ADDITIVE) {
        if (max(texel.r, max(texel.g, texel.b)) < 0.1) { return false; }
    } else if (glass) {
        // The camera sees every texel of glass: the clear ones colour the view and reflect.
        if (view) { return true; }
        if (kind == FLUX_FOR_SHADOW) {
#if defined(VPT_SHADOW_TINT_MODEL) && VPT_SHADOW_TINT_MODEL != 0
            passed *= clamp(viewGlassTintBedrock(texel.rgb * colour.rgb, alpha), vec3(0.0), vec3(1.0));
#else
            passed *= clamp(glassTint(texel.rgb * colour.rgb, alpha), vec3(0.0), vec3(1.0));
#endif
        } else if (kind == FLUX_FOR_LIGHT && alpha <= 0.9) {
            fluxNotePane(t, glassTint(texel.rgb * colour.rgb, alpha));
        }
        return alpha > 0.9;
    } else if (mode == ALPHA_MODE_CUTOUT) {
        return alpha >= CUTOUT_ALPHA_THRESHOLD;
    } else if (mode == ALPHA_MODE_DECAL) {
        alpha = decalAlpha(alpha, texel.rgb);
    }
    return alpha >= (view ? VEIL_CLEAR : 0.5);
}

// The marks of a triangle's surface (util/vertex.glsl).
uint fluxFlags(uint geometry, uint primitive) {
    uint i0, i1, i2;
    loadTriangleIndices(geometry, primitive, i0, i1, i2);
    GpuAddress address = materialBufferAddrs.addrs[geometry];
    return isCompactAddress(address) ? CompactWords(untagAddress(address)).w[4] :
                                       MaterialBuffer(address).vertices[i0].packedData;
}

// Whether the view may go on through a face it met: world/flux/through.comp then has a closer look.
bool fluxMayPass(uint geometry, uint primitive) {
    uint group = hitGroups.groups[geometry];
    if (group == FLUX_GROUP_CLOUDS || group == FLUX_GROUP_WATER_MASK || group == FLUX_GROUP_TRANSPARENT_ONLY) { return true; }
    uint flags = fluxFlags(geometry, primitive);
    uint mode = getAlphaMode(flags);
    // A drop of a splash comes with the particles that have holes and no more; it is clear all the same.
    return radianteIsWater(flags) || radianteIsGlass(flags) || radianteIsBlend(flags) || radianteIsSplash(flags) ||
           (mode != ALPHA_MODE_OPAQUE && mode != ALPHA_MODE_CUTOUT && mode != ALPHA_MODE_GLASS_FROST);
}

// How many holes of leaves, grass and the like a ray that gathers light goes through before one stops it. Each is a turn of
// the loop below with a texture read, and in a wood a few rays took dozens, which their whole group waits for.
#ifndef FLUX_MOST_HOLES
#    define FLUX_MOST_HOLES 6
#endif

// The nearest surface along a ray, written down for fluxHitOf, or 0 when there is none. For a light's ray something in its
// way, not the nearest, and of that only how far off it is; in `passed`, what of the light gets by.
uvec4 fluxTrace(const uint kind, uint mask, vec3 origin, vec3 direction, float reach, out vec3 passed) {
    passed = vec3(1.0);
    rayQueryEXT query;
    rayQueryInitializeEXT(query, topLevelAS, kind == FLUX_FOR_SHADOW ? gl_RayFlagsTerminateOnFirstHitEXT | VPT_OMM_2STATE_FLAG :
                                               kind == FLUX_FOR_FALL   ? gl_RayFlagsNoOpaqueEXT :
                                                                          gl_RayFlagsNoneEXT,
                          mask, origin, kind == FLUX_FOR_LIGHT || kind == FLUX_FOR_SHADOW ? 0.0 : 0.0002, direction, reach);
    int holes = 0;
    VptLodWindow far = vptLodWindow(worldUBO.lodCoverageAddressLo, worldUBO.lodCoverageAddressHi, worldUBO.cameraPos.xyz);
    while (rayQueryProceedEXT(query)) {
        uint instance = uint(rayQueryGetIntersectionInstanceCustomIndexEXT(query, false));
        // Distant Horizons' terrain is not there where the world's own is built (world/default.rahit): drawn over it, whole
        // sections of it came and went as the player walked.
        bool distant = vptLodInWindow(far, instance);
        if (distant && vptLodHidden(far, worldUBO.lodCoverageAddressLo, worldUBO.lodCoverageAddressHi,
                                    origin.xz + direction.xz * (rayQueryGetIntersectionTEXT(query, false) + 0.01))) {
            continue;
        }
        uint geometry = getGeometryBufferIndex(instance,
                                               uint(rayQueryGetIntersectionGeometryIndexEXT(query, false)));
        vec2 at = rayQueryGetIntersectionBarycentricsEXT(query, false);
#ifndef RADIANTE_HOOK_GLASS_FROST_DEFAULT
        g_frostAt = origin + direction * rayQueryGetIntersectionTEXT(query, false);
#endif
        // Nor is its water for a view that is in the water: it lies a little lower than the near one's.
        if (distant && kind == FLUX_FOR_VIEW && (g_viewFlags & FLUX_IN_WATER) != 0u &&
            radianteIsWater(fluxFlags(geometry, uint(rayQueryGetIntersectionPrimitiveIndexEXT(query, false))))) {
            continue;
        }
        vec3 along = kind == FLUX_FOR_VIEW ? rayQueryGetIntersectionObjectRayDirectionEXT(query, false) : direction;
        if (fluxStops(kind, geometry, uint(rayQueryGetIntersectionPrimitiveIndexEXT(query, false)),
                       vec3(1.0 - at.x - at.y, at), rayQueryGetIntersectionTEXT(query, false), along, passed) ||
            (kind == FLUX_FOR_LIGHT && ++holes > FLUX_MOST_HOLES)) {
            rayQueryConfirmIntersectionEXT(query);
        }
    }
    bool nothing = rayQueryGetIntersectionTypeEXT(query, true) == gl_RayQueryCommittedIntersectionNoneEXT;
    if (kind == FLUX_FOR_LIGHT) {
        float end = nothing ? INF_DISTANCE : rayQueryGetIntersectionTEXT(query, true);
        if (g_paneAt.x < end) { passed *= unpackUnorm4x8(g_paneTint.x).rgb; }
        if (g_paneAt.y < end) { passed *= unpackUnorm4x8(g_paneTint.y).rgb; }
    }
    if (nothing) { return uvec4(0u); }
    if (kind == FLUX_FOR_SHADOW) { return uvec4(floatBitsToUint(max(rayQueryGetIntersectionTEXT(query, true), 1e-6)), 0u, 0u, 0u); }
    uint instance = uint(rayQueryGetIntersectionInstanceCustomIndexEXT(query, true));
    uint geometry = uint(rayQueryGetIntersectionGeometryIndexEXT(query, true));
    uint primitive = uint(rayQueryGetIntersectionPrimitiveIndexEXT(query, true));
    uvec4 record = uvec4(floatBitsToUint(max(rayQueryGetIntersectionTEXT(query, true), 1e-6)), (instance << 10u) | geometry,
                         primitive, packUnorm2x16(rayQueryGetIntersectionBarycentricsEXT(query, true)));
    if (kind == FLUX_FOR_VIEW && fluxMayPass(getGeometryBufferIndex(instance, geometry), primitive)) {
        record.z |= FLUX_THROUGH;
    }
    return record;
}

#endif // VPT_FLUX_TRACE_GLSL
