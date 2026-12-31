#ifndef VERTEX_GLSL
#define VERTEX_GLSL

#include "common/shared.hpp"
#include "common/constants.glsl"
#include "util/address.glsl"

const uint USE_COLOR_LAYER_BIT = 1u << 0u;
const uint USE_TEXTURE_BIT = 1u << 1u;
const uint USE_OVERLAY_BIT = 1u << 2u;
const uint USE_GLINT_BIT = 1u << 3u;
const uint USE_NORM_BIT = 1u << 4u;
const uint USE_LIGHT_BIT = 1u << 5u;
// Ice, packed ice, blue ice and snow: lit a little past the terminator and from behind (translucentBackLight).
const uint FROST_SURFACE_BIT = 1u << 6u;
// The local player's item whose diffuse lighting is supplied by a dedicated held light.
const uint HELD_LIGHT_SURFACE_BIT = 1u << 7u;
const uint ALPHA_MODE_SHIFT = 8u;
const uint COORDINATE_SHIFT = 12u;
// Never carved by a height map, whatever its texture: the entities Minecraft draws pulled towards the camera.
const uint FLAT_SURFACE_BIT = 1u << 15u;
const uint EMISSION_OVERRIDE_BIT = 1u << 16u;
// The surface of water, marked by the section builder.
const uint WATER_SURFACE_BIT = 1u << 17u;
// Rain sheets, marked by the weather collector: their texture falls while the sheet stands still.
const uint RAIN_SURFACE_BIT = 1u << 18u;
// What the player holds in first person.
const uint HELD_SURFACE_BIT = 1u << 19u;
// Glass blocks and panes: their see-through texels are a clear pane that reflects and refracts, as in Bedrock RTX,
// not holes the ray passes through untouched.
const uint GLASS_SURFACE_BIT = 1u << 20u;
// Grass, flowers, bushes: left out far from the camera with foliage culling.
const uint PLANT_SURFACE_BIT = 1u << 21u;
// Glass panes, and whether their top and bottom caps are open to air (see common/seamless_glass.glsl).
const uint PANE_SURFACE_BIT = 1u << 22u;
const uint PANE_CAP_UP_BIT = 1u << 23u;
const uint PANE_CAP_DOWN_BIT = 1u << 24u;
// Ice, slime and honey blocks: seen through as glass is by Radiante PT, as Bedrock RTX draws
// every block of its blended layer.
const uint BLEND_SURFACE_BIT = 1u << 25u;
// A light block in a state that gives no light while drawing the sprites its lit states glow with (unlit redstone
// ore): it does not glow.
const uint UNLIT_SURFACE_BIT = 1u << 26u;
// Thin foliage and fibres that let light through, besides leaves and small plants: vines, roots and moss that hang,
// lily pads, sugar cane, kelp, bamboo, cobwebs, and every particle.
const uint THIN_SURFACE_BIT = 1u << 27u;
// The surface of lava, marked by the section builder.
const uint LAVA_SURFACE_BIT = 1u << 28u;
// A layer drawn over a face of the same model and lifted off it (the grass block's side overlay): not carved by
// height maps, which along its edges let the view through to the face under it.
const uint LAYER_SURFACE_BIT = 1u << 29u;
// Leaves of every tree, marked by the section builder.
const uint LEAVES_SURFACE_BIT = 1u << 30u;
// A glow given per vertex that is also a light of the section's list (powered redstone dust): the bounce that reaches
// it leaves its glow out where the surface before already sampled it, as for glowing texels.
const uint GLOW_LIGHT_SURFACE_BIT = 1u << 31u;

// The per-geometry vertex buffer address tables (set 1 bindings 4 and 5), visible to the hit stages only.
layout(set = 1, binding = 4) readonly buffer PositionBufferAddr {
    GpuAddress addrs[];
}
positionBufferAddrs;

layout(set = 1, binding = 5) readonly buffer MaterialBufferAddr {
    GpuAddress addrs[];
}
materialBufferAddrs;

layout(std430, buffer_reference, buffer_reference_align = 8) readonly buffer PositionBuffer {
    PositionVertex vertices[];
}
positionBuffer;

layout(std430, buffer_reference, buffer_reference_align = 8) readonly buffer MaterialBuffer {
    PackedMaterialVertex vertices[];
}
materialBuffer;

// Chunk geometry uses a compact layout, marked by the lowest bit of its buffer addresses (see packChunkGeometry in
// core/render/chunks.cpp). These words give 4-byte access into it.
layout(std430, buffer_reference, buffer_reference_align = 4) readonly buffer CompactWords {
    uint w[];
};

const uint COMPACT_ADDRESS_TAG = 1u;

bool isCompactAddress(GpuAddress address) {
    return (address.x & COMPACT_ADDRESS_TAG) != 0u;
}

GpuAddress untagAddress(GpuAddress address) {
    return GpuAddress(address.x & ~COMPACT_ADDRESS_TAG, address.y);
}

vec2 materialSignNotZero(vec2 v) {
    return vec2(v.x >= 0.0 ? 1.0 : -1.0, v.y >= 0.0 ? 1.0 : -1.0);
}

// See PackedMaterialVertex in common/shared.hpp for the layout.
MaterialVertex unpackMaterialVertex(PackedMaterialVertex p) {
    MaterialVertex m;
    if (p.normal == 0x80008000u) {
        m.norm = vec3(0.0);
    } else {
        vec2 e = unpackSnorm2x16(p.normal);
        vec3 n = vec3(e, 1.0 - abs(e.x) - abs(e.y));
        if (n.z < 0.0) { n.xy = (1.0 - abs(n.yx)) * materialSignNotZero(n.xy); }
        m.norm = normalize(n);
    }
    m.textureID = p.textures & 0xFFFFu;
    m.colorLayer = unpackUnorm4x8(p.color);
    m.textureUV = vec2(p.u, p.v);
    m.overlayUV = ivec2(int(p.overlay << 16u) >> 16, int(p.overlay) >> 16);
    m.glintUV = unpackHalf2x16(p.glintUV);
    m.glintTexture = p.textures >> 16u;
    m.albedoEmission = p.albedoEmission;
    bool overridden = (p.packedData & EMISSION_OVERRIDE_BIT) != 0u;
    uint rgb = ((p.light >> 8u) & 255u) | ((p.light >> 24u) << 8u) |
               (((p.overlay >> 8u) & 255u) << 16u) | ((p.overlay >> 24u) << 24u);
    m.emissionTint = overridden ? vec3(rgb & 511u, (rgb >> 9u) & 511u, (rgb >> 18u) & 511u) *
                                 exp2(float(rgb >> 27u) - 24.0) : vec3(1.0);
    m.emissionMultiplier = max(m.emissionTint.r, max(m.emissionTint.g, m.emissionTint.b));
    m.emissionPad = 0u;
    m.lightUV = overridden ? ivec2(int(p.light & 255u), int((p.light >> 16u) & 255u)) :
                            ivec2(int(p.light & 65535u), int(p.light >> 16u));
    if (overridden) m.overlayUV = ivec2(int(p.overlay & 255u), int((p.overlay >> 16u) & 255u));
    m.packedData = p.packedData;
    return m;
}

uint getGeometryBufferIndex(uint instanceID, uint geometryID) {
    return blasOffsets.offsets[instanceID] + geometryID;
}

bool hasColorLayer(uint packedData) {
    return (packedData & USE_COLOR_LAYER_BIT) != 0u;
}

bool hasTexture(uint packedData) {
    return (packedData & USE_TEXTURE_BIT) != 0u;
}

bool hasOverlay(uint packedData) {
    return (packedData & USE_OVERLAY_BIT) != 0u;
}

// How much of the enchantment glint (its texture, squared into linear light) is added to a surface's colour. Vanilla
// adds the glint over the lit picture in display space, where it stays a faint moving sheen; added to the albedo here,
// the sun lit it in full and dark armor turned a saturated violet.
const float GLINT_STRENGTH = 0.3;

bool hasGlint(uint packedData) {
    return (packedData & USE_GLINT_BIT) != 0u;
}

bool isHeldLightSurface(uint packedData) {
    return (packedData & HELD_LIGHT_SURFACE_BIT) != 0u;
}

bool isHeldSurface(uint packedData) {
    return (packedData & HELD_SURFACE_BIT) != 0u;
}

bool isRainSurface(uint packedData) {
    return (packedData & RAIN_SURFACE_BIT) != 0u;
}

bool isPaneSurface(uint packedData) {
    return (packedData & PANE_SURFACE_BIT) != 0u;
}

bool isPlantSurface(uint packedData) {
    return (packedData & PLANT_SURFACE_BIT) != 0u;
}

bool isGlassSurface(uint packedData) {
    return (packedData & GLASS_SURFACE_BIT) != 0u;
}

bool isBlendSurface(uint packedData) {
    return (packedData & BLEND_SURFACE_BIT) != 0u;
}

bool isUnlitSurface(uint packedData) {
    return (packedData & UNLIT_SURFACE_BIT) != 0u;
}

bool isLayerSurface(uint packedData) {
    return (packedData & LAYER_SURFACE_BIT) != 0u;
}

bool isLavaSurface(uint packedData) {
    return (packedData & LAVA_SURFACE_BIT) != 0u;
}

bool isGlowLightSurface(uint packedData) {
    return (packedData & GLOW_LIGHT_SURFACE_BIT) != 0u;
}

bool isFrostSurface(uint packedData) {
    return (packedData & FROST_SURFACE_BIT) != 0u;
}

bool isThinSurface(uint packedData) {
    return (packedData & THIN_SURFACE_BIT) != 0u;
}

bool isLeavesSurface(uint packedData) {
    return (packedData & LEAVES_SURFACE_BIT) != 0u;
}

bool isWaterSurface(uint packedData) {
    return (packedData & WATER_SURFACE_BIT) != 0u;
}

uint getAlphaMode(uint packedData) {
    return (packedData >> ALPHA_MODE_SHIFT) & 0xFu;
}

uint getCoordinate(uint packedData) {
    return (packedData >> COORDINATE_SHIFT) & 0x7u;
}

bool isFlatSurface(uint packedData) {
    return (packedData & FLAT_SURFACE_BIT) != 0u;
}

uint compactIndex16(CompactWords words, uint k) {
    return (words.w[k >> 1u] >> ((k & 1u) * 16u)) & 0xFFFFu;
}

void loadTriangleIndices(uint geometryBufferIndex, uint primitiveID, out uint i0, out uint i1, out uint i2) {
    GpuAddress indexAddress = indexBufferAddrs.addrs[geometryBufferIndex];
    uint indexBaseID = 3u * primitiveID;
    if (isCompactAddress(indexAddress)) {
        CompactWords words = CompactWords(untagAddress(indexAddress));
        i0 = compactIndex16(words, indexBaseID);
        i1 = compactIndex16(words, indexBaseID + 1u);
        i2 = compactIndex16(words, indexBaseID + 2u);
        return;
    }
    IndexBuffer indexBuffer = IndexBuffer(indexAddress);
    i0 = indexBuffer.indices[indexBaseID];
    i1 = indexBuffer.indices[indexBaseID + 1u];
    i2 = indexBuffer.indices[indexBaseID + 2u];
}

void loadTrianglePositions(uint geometryBufferIndex,
                           uint i0,
                           uint i1,
                           uint i2,
                           out PositionVertex p0,
                           out PositionVertex p1,
                           out PositionVertex p2) {
    GpuAddress positionAddress = positionBufferAddrs.addrs[geometryBufferIndex];
    if (isCompactAddress(positionAddress)) {
        CompactWords words = CompactWords(untagAddress(positionAddress));
        p0.pos = vec3(unpackHalf2x16(words.w[i0 * 2u]), unpackHalf2x16(words.w[i0 * 2u + 1u]).x);
        p1.pos = vec3(unpackHalf2x16(words.w[i1 * 2u]), unpackHalf2x16(words.w[i1 * 2u + 1u]).x);
        p2.pos = vec3(unpackHalf2x16(words.w[i2 * 2u]), unpackHalf2x16(words.w[i2 * 2u + 1u]).x);
        p0.pad0 = 0u;
        p1.pad0 = 0u;
        p2.pad0 = 0u;
        return;
    }
    PositionBuffer positionBufferRef = PositionBuffer(positionAddress);
    p0 = positionBufferRef.vertices[i0];
    p1 = positionBufferRef.vertices[i1];
    p2 = positionBufferRef.vertices[i2];
}

void loadTriangleMaterial(uint geometryBufferIndex,
                          uint i0,
                          uint i1,
                          uint i2,
                          out MaterialVertex m0,
                          out MaterialVertex m1,
                          out MaterialVertex m2) {
    GpuAddress materialAddress = materialBufferAddrs.addrs[geometryBufferIndex];
    if (isCompactAddress(materialAddress)) {
        CompactWords words = CompactWords(untagAddress(materialAddress));
        PackedMaterialVertex perGeometry;
        perGeometry.textures = words.w[0];
        perGeometry.overlay = words.w[1];
        perGeometry.glintUV = words.w[2];
        perGeometry.albedoEmission = uintBitsToFloat(words.w[3]);
        perGeometry.packedData = words.w[4];
        uint indicesOf[3] = uint[3](i0, i1, i2);
        MaterialVertex result[3];
        for (int k = 0; k < 3; k++) {
            uint base = 5u + indicesOf[k] * 5u;
            PackedMaterialVertex p = perGeometry;
            p.normal = words.w[base];
            p.color = words.w[base + 1u];
            p.u = uintBitsToFloat(words.w[base + 2u]);
            p.v = uintBitsToFloat(words.w[base + 3u]);
            p.light = words.w[base + 4u];
            result[k] = unpackMaterialVertex(p);
        }
        m0 = result[0];
        m1 = result[1];
        m2 = result[2];
        return;
    }
    MaterialBuffer materialBufferRef = MaterialBuffer(materialAddress);
    m0 = unpackMaterialVertex(materialBufferRef.vertices[i0]);
    m1 = unpackMaterialVertex(materialBufferRef.vertices[i1]);
    m2 = unpackMaterialVertex(materialBufferRef.vertices[i2]);
}

void loadTriangle(uint geometryBufferIndex,
                  uint primitiveID,
                  out uint i0,
                  out uint i1,
                  out uint i2,
                  out PositionVertex p0,
                  out PositionVertex p1,
                  out PositionVertex p2,
                  out MaterialVertex m0,
                  out MaterialVertex m1,
                  out MaterialVertex m2) {
    loadTriangleIndices(geometryBufferIndex, primitiveID, i0, i1, i2);
    loadTrianglePositions(geometryBufferIndex, i0, i1, i2, p0, p1, p2);
    loadTriangleMaterial(geometryBufferIndex, i0, i1, i2, m0, m1, m2);
}

#endif
