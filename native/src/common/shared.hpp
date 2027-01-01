// Data that crosses between C++ and the shaders: vertex formats and the uniform blocks. Both languages compile this
// one file (the T_ types come from mapping.hpp), so a member added here appears on both sides at once.
//
// Layout rules for anyone editing it:
//   - Members are only ever appended or put in place of padding. Shaders read these by offset, Java writes the start
//     of WorldUBO byte by byte, and render/buffers.cpp asserts the offsets that Java depends on.
//   - C++ lays members out by natural alignment, the uniform blocks by std140. The two agree only when every vec3 is
//     followed by a 4-byte scalar and every vec4/mat4 starts on 16 bytes, which is what the pad members are for.
#ifndef SHARED_HPP
#define SHARED_HPP

#include "common/mapping.hpp"

// Largest finite half float: the "nothing was hit" distance, safe to store in 16-bit targets.
#define INF_DISTANCE 65504.0
#define PI 3.14159265358979323
#define INV_PI 0.31830988618379067
#define TWO_PI 6.28318530717958648
#define INV_4_PI 0.07957747154594766

// Slots in WorldUBO.packParams: shader pack settings the shaders read live instead of having them compiled in. radiante-pt
// takes about 60; 256 leaves a pack that extends it room for its own. 4 KB of the world uniform, well inside the
// 16 KB every Vulkan device allows a uniform buffer.
#define PRISM_PACK_PARAM_COUNT 256
#define PRISM_WATER_RIPPLE_MAX 16
#define PRISM_SNOW_PRINT_MAX 128

#ifdef __cplusplus
namespace gpu {
namespace VertexFormat {
#endif

// ---------------------------------------------------------------------------------------------------------------------
// Vertex formats. The Position* ones follow Minecraft's vertex formats of the same names: "uv0" is the texture
// coordinate, "uv1" the overlay, "uv2" the lightmap, and a packed normal uses only its first three bytes.
// ---------------------------------------------------------------------------------------------------------------------

struct PositionOnly {
    T_VEC3 position;
};

struct PositionTexColor {
    T_VEC3 position;
    T_VEC2 uv;
    T_UINT color;
};

struct PositionColor {
    T_VEC3 position;
    T_UINT color;
};

struct PositionColorNormal {
    T_VEC3 position;
    T_UINT color;
    T_UINT normal;
};

struct PositionTex {
    T_VEC3 position;
    T_VEC2 uv;
};

struct PositionColorTexLight {
    T_VEC3 position;
    T_UINT color;
    T_VEC2 uv0;
    T_UINT uv2;
};

struct PositionColorLight {
    T_VEC3 position;
    T_UINT color;
    T_UINT uv2;
};

struct PositionTexColorLight {
    T_VEC3 position;
    T_VEC2 uv0;
    T_UINT color;
    T_UINT uv2;
};

struct PositionTexColorNormal {
    T_VEC3 position;
    T_VEC2 uv0;
    T_UINT color;
    T_UINT normal;
};

struct PositionTexLightColor {
    T_VEC3 position;
    T_VEC2 uv0;
    T_UINT uv2;
    T_UINT color;
};

struct PositionColorTexLightNormal {
    T_VEC3 position;
    T_UINT color;
    T_VEC2 uv0;
    T_UINT uv2;
    T_UINT normal;
};

struct PositionColorTexOverlayLightNormal {
    T_VEC3 position;
    T_UINT color;
    T_VEC2 uv0;
    T_UINT uv1;
    T_UINT uv2;
    T_UINT normal;
};

// Everything one vertex of a world or entity mesh can carry before it is split into position and material. The use*
// flags say which of the optional inputs below them are meaningful, since a single format serves every mesh.
struct PBRVertex {
    T_VEC3 pos;
    T_UINT useNorm;

    T_VEC3 norm;
    T_UINT useColorLayer;

    T_VEC4 colorLayer;

    T_UINT useTexture;
    T_UINT useOverlay;
    T_VEC2 textureUV;

    T_IVEC2 overlayUV;
    T_UINT useGlint;
    T_UINT textureID;

    T_VEC2 glintUV;
    T_UINT glintTexture;
    T_UINT useLight;

    T_IVEC2 lightUV;
    T_UINT coordinate;
    T_FLOAT albedoEmission;

    // Section geometry carries its wind code in x (util/wind.glsl): 0 for a vertex that stays put. y and z are unused
    // there; the star pass reads all three.
    T_VEC3 postBase;
    T_UINT alphaMode;
};

// The position half of a PBRVertex (Vertex::buildPositionVertices); pad0 keeps the stride at 16 bytes.
struct PositionVertex {
    T_VEC3 pos;
    T_UINT pad0;
};

// The shading half of a vertex, as the shaders work with it. Not what the buffers store: see PackedMaterialVertex.
struct MaterialVertex {
    T_VEC3 norm;
    T_UINT textureID;

    T_VEC4 colorLayer;

    T_VEC2 textureUV;
    T_IVEC2 overlayUV;

    T_VEC2 glintUV;
    T_UINT glintTexture;
    T_FLOAT albedoEmission;

    T_IVEC2 lightUV;
    T_UINT packedData;
    T_FLOAT emissionMultiplier;
    T_VEC3 emissionTint;
    T_UINT emissionPad;
};

// MaterialVertex as the material buffers hold it, in 40 bytes instead of 80. At far render distances those buffers
// were most of the video memory in use (5.4 GB of 9 at 32 chunks). loadTriangleMaterial in the shaders unpacks it into
// a MaterialVertex, so nothing after that point sees the difference.
struct PackedMaterialVertex {
    T_UINT normal;          // octahedral, 2 x snorm16; 0x80008000 means no normal
    T_UINT textures;        // textureID in the low 16 bits, glintTexture in the high 16
    T_UINT color;           // colorLayer as 4 x unorm8
    T_FLOAT u;              // textureUV kept as full floats: weather and some entity UVs run far past 1
    T_FLOAT v;
    T_UINT overlay;         // overlayUV as 2 x int16
    T_UINT glintUV;         // 2 x half float
    T_FLOAT albedoEmission; // unchanged
    T_UINT light;           // lightUV as 2 x uint16
    T_UINT packedData;      // unchanged
};

#ifdef __cplusplus
} // namespace VertexFormat

static_assert(sizeof(VertexFormat::PackedMaterialVertex) == 40);
static_assert(sizeof(VertexFormat::MaterialVertex) == 96);
static_assert(offsetof(VertexFormat::MaterialVertex, lightUV) == 64);
static_assert(offsetof(VertexFormat::MaterialVertex, packedData) == 72);

// PBRVertex is written by Java at fixed offsets (PBRVertexWriter.STRIDE and its OFF_* constants): a member moved
// here without moving it there would be read as another one, with nothing else to say so.
static_assert(sizeof(VertexFormat::PBRVertex) == 128, "PBRVertexWriter.STRIDE");
static_assert(offsetof(VertexFormat::PBRVertex, pos) == 0, "PBRVertexWriter.OFF_POS");
static_assert(offsetof(VertexFormat::PBRVertex, useNorm) == 12, "PBRVertexWriter.OFF_USE_NORM");
static_assert(offsetof(VertexFormat::PBRVertex, norm) == 16, "PBRVertexWriter.OFF_NORM");
static_assert(offsetof(VertexFormat::PBRVertex, useColorLayer) == 28, "PBRVertexWriter.OFF_USE_COLOR");
static_assert(offsetof(VertexFormat::PBRVertex, colorLayer) == 32, "PBRVertexWriter.OFF_COLOR");
static_assert(offsetof(VertexFormat::PBRVertex, useTexture) == 48, "PBRVertexWriter.OFF_USE_TEXTURE");
static_assert(offsetof(VertexFormat::PBRVertex, useOverlay) == 52, "PBRVertexWriter.OFF_USE_OVERLAY");
static_assert(offsetof(VertexFormat::PBRVertex, textureUV) == 56, "PBRVertexWriter.OFF_TEXTURE_UV");
static_assert(offsetof(VertexFormat::PBRVertex, overlayUV) == 64, "PBRVertexWriter.OFF_OVERLAY_UV");
static_assert(offsetof(VertexFormat::PBRVertex, useGlint) == 72, "PBRVertexWriter.OFF_USE_GLINT");
static_assert(offsetof(VertexFormat::PBRVertex, textureID) == 76, "PBRVertexWriter.OFF_TEXTURE_ID");
static_assert(offsetof(VertexFormat::PBRVertex, glintUV) == 80, "PBRVertexWriter.OFF_GLINT_UV");
static_assert(offsetof(VertexFormat::PBRVertex, glintTexture) == 88, "PBRVertexWriter.OFF_GLINT_TEXTURE");
static_assert(offsetof(VertexFormat::PBRVertex, useLight) == 92, "PBRVertexWriter.OFF_USE_LIGHT");
static_assert(offsetof(VertexFormat::PBRVertex, lightUV) == 96, "PBRVertexWriter.OFF_LIGHT_UV");
static_assert(offsetof(VertexFormat::PBRVertex, coordinate) == 104, "PBRVertexWriter.OFF_COORDINATE");
static_assert(offsetof(VertexFormat::PBRVertex, albedoEmission) == 108, "PBRVertexWriter.OFF_ALBEDO_EMISSION");
static_assert(offsetof(VertexFormat::PBRVertex, postBase) == 112, "PBRVertexWriter.OFF_WIND, OFF_CAST_LIGHT, OFF_CAST_COLOR");
static_assert(offsetof(VertexFormat::PBRVertex, alphaMode) == 124, "PBRVertexWriter.OFF_ALPHA_MODE");

namespace Data {
#endif

// ---------------------------------------------------------------------------------------------------------------------
// Uniform and storage blocks.
// ---------------------------------------------------------------------------------------------------------------------

// Per-frame state of the world. Java writes everything before packParams (736 bytes, BufferProxy.java's
// WORLD_UBO_SIZE) each frame; the native side fills the fields marked as set natively and packParams before upload.
// Offsets in the comments are bytes, identical in C++ and std140.
struct WorldUBO {
    // ---- Camera (0..399)
    T_MAT4 cameraViewMat;
    // The view with Java's camera shake applied; primary rays start from this one.
    T_MAT4 cameraEffectedViewMat;
    T_MAT4 cameraProjMat;
    T_MAT4 cameraViewMatInv;
    T_MAT4 cameraEffectedViewMatInv;
    T_MAT4 cameraProjMatInv;
    T_VEC2 cameraJitter;
    T_FLOAT gameTime;
    T_UINT seed;

    // ---- Textures and fog (400..511)
    T_MAT4 textureMat;

    T_UINT overlayTextureID;
    // Bit 0: first person. Bit 1: the first person hands are drawn this frame (the hand rays are traced only then).
    T_UINT isFirstPerson;
    T_FLOAT fogStart;
    T_FLOAT fogEnd;

    T_VEC4 fogColor;

    T_UINT fogType;
    T_UINT skyType;
    // Non-zero while some entity glows, so the outline rays only run when there is something to find.
    T_UINT hasGlowOutline;
    // Non-zero when block lights are sampled directly: the option is on and Block Emission fills the light list.
    T_UINT blockLightSampling;

    // ---- World position (512..575)
    T_DVEC4 T_DVEC4_NAME(cameraPos); // w unused
    T_IVEC4 chunkGridInfo;          // xyz: grid size in sections, w: lowest section y
    T_IVEC4 chunkStorageSectionPos; // xyz: BuiltChunkStorage's section origin

    // ---- Textures and lighting (576..655)
    T_UINT endSkyTextureID;
    T_UINT endPortalTextureID;
    T_UINT lightMapTextureID;
    // tan(hudFov / 2) / tan(fov / 2). Minecraft draws the first person hand with a fixed 70 degree field of view
    // (Camera.calculateHudFov) whatever the setting, so the hand keeps its size while the world widens or narrows;
    // primary rays that look for the hand are scaled by this to match.
    T_FLOAT handFovScale;

    // Light from what the main hand holds (torch, lantern, glowstone...). Pos: xyz relative to the camera, w its reach
    // in blocks. Color: rgb its radiance, w non-zero while there is one.
    T_VEC4 heldLightPos;
    T_VEC4 heldLightColor;

    // Always 0: nothing uses it, but shader packs know its place.
    T_UINT parallaxTransparentEdges;
    // Player brightness sliders, 1 meaning the shader pack's own values: sun and day sky, moon and night sky, and
    // light-giving blocks (their glow and the light they cast).
    T_FLOAT sunBrightness;
    T_FLOAT moonBrightness;
    T_FLOAT emissionBrightness;
    // Always 0, as parallaxTransparentEdges.
    T_UINT pixelLighting;
    // Ray reach for terrain in blocks when it has to go past the usual distance (Distant Horizons terrain); else 0.
    T_FLOAT traceDistance;
    // Blocks the rain fell since the last frame. The drops scroll down a texture on sheets that never move, so their
    // motion vectors come from this; without it the upscalers smear the drops into streaks.
    T_FLOAT rainFallPerFrame;
    // Brightness of what the player holds, its glow and the light it casts, kept apart from emissionBrightness so the
    // two can be set separately.
    T_FLOAT heldLightBrightness;

    // ---- Mostly set natively (656..703)
    // Frames rendered so far.
    T_UINT frameCounter;
    // Lights inside emissive entities (dropped items, item frames...), sampled with the block lights: their count and
    // the device address of their buffer, split in two 32-bit halves.
    T_UINT entityLightCount;
    T_UINT entityLightAddressLo;
    T_UINT entityLightAddressHi;
    T_UINT entityLightPad;
    // Distant Horizons coverage (Chunks::updateLodCoverage) as a device address, 0 without far terrain: far terrain is
    // hidden per ray wherever the near terrain is built.
    T_UINT lodCoverageAddressLo;
    T_UINT lodCoverageAddressHi;
    T_UINT lodCoveragePad0;
    T_UINT lodCoveragePad1;
    // Foliage wind (util/wind.glsl), written by Java: the wind time in seconds of game time, the player's strength (0
    // with wind off) and the weather's (1 in clear weather, more in rain and thunder). The native pass that moves
    // foliage reads them too.
    T_FLOAT windTime;
    T_FLOAT windStrength;
    // std140 starts the next vec4 at 704; C++ would put it at 700 without this one.
    T_FLOAT windWeather;

    // ---- Off hand (704..735)
    // The off hand's light, laid out like heldLightPos / heldLightColor, so a torch in each hand lights both sides.
    T_VEC4 offHandLightPos;
    T_VEC4 offHandLightColor;

    // ---- Shader pack settings (736..4831), never written by Java
    // The pack's settings marked "runtime" in its configs.json, one slot each in the order the pack lists them: a
    // number in x (an int, a bool as 0 or 1, a choice as its index), a vec3 in xyz. Buffers::setPackParams copies
    // them in every frame, so changing one needs no shader rebuild.
    T_VEC4 packParams[PRISM_PACK_PARAM_COUNT];

    // Native-only, appended so Java's prefix and the pack parameter offsets remain unchanged.
    // xy=min, zw=max in NDC; overwritten with this frame's HAND_MASK instance envelope during TLAS preparation.
    T_VEC4 handPrimaryBounds;
    // Physical thin-lens camera (Photo Mode): x=aperture radius (blocks, 0=pinhole), y=focus distance (blocks),
    // z=aperture blades (0=round, >=3=polygon), w=blade rotation (radians).
    T_VEC4 cameraLens;
    // cameraPos again in 32 bits, for GPUs without 64 bit floats (RADIANTE_NO_FLOAT64 in mapping.hpp).
    T_VEC4 cameraPosFloat;
    // The last places where the world's light changed: a section built anew (a block, a door, a lamp), or the time set.
    // xyz: where, relative to the camera; w: how many frames ago (255: longer, or none) plus 256 times how many blocks
    // around it that reaches. Light kept from before the change is wrong there (world/flux/flux_change.glsl).
    T_VEC4 lightChanges[4];
    // The part of the render size images this frame is traced in, from their first corner on (traced_size.hpp): xy in
    // pixels, zw as a share of them. All of it unless Automatic Resolution made it smaller.
    T_VEC4 tracedSize;
};

struct SkyUBO {
    T_VEC3 baseColor;
    T_UINT skyType;

    T_VEC4 horizonColor;

    T_VEC3 sunDirection;
    T_UINT isSunRisingOrSetting;

    T_UINT isSkyDark;
    T_UINT hasBlindnessOrDarkness;
    T_UINT cameraSubmersionType;
    T_UINT moonPhase;
    T_FLOAT rainGradient;

    T_UINT sunTextureID;
    T_UINT moonTextureID;
    // Night vision strength 0..1, fading out over its last ten seconds like vanilla's. Vanilla applies it through the
    // lightmap, which the ray tracer never reads, so the shaders get it here.
    T_FLOAT nightVision;

    // Each body's rectangle (u0, v0, u1, v1) in the celestials atlas. Minecraft 26.3 stitches the sun and all eight
    // moon phases into one atlas built at runtime, so there is no whole texture or fixed grid to sample; Java picks
    // the phase and sends its rectangle.
    T_VEC4 sunUvRect;
    T_VEC4 moonUvRect;

    // Biome haze blended around the camera on the Java side. rgb: the scattering share of the extinction (the haze's
    // tint), a: extinction per block. All zero with the option off, outside the overworld sky, or when the camera is
    // out of sky light.
    T_VEC4 biomeFog;

    // xyz: the axis the sun and moon turn around, which vanilla keeps along one edge of their square sprites.
    // w: 1 to orient the sprites to it (the "Vanilla Sun/Moon Orientation" option), 0 for a free basis.
    T_VEC4 celestialAxis;

    // rgb: each channel's extinction relative to biomeFog.a. A Bedrock RTX fog that absorbs more blue than red turns
    // distant things orange; Radiante's own grey haze uses (1, 1, 1).
    T_VEC4 biomeFogChroma;
    // x: world height below which the haze is at full density, y: height where it has thinned to nothing. Radiante's
    // own haze never thins, so both sit far above the world. z: how open the camera is to the sky (its sky light,
    // 0..1, eased), set with or without Biome Ambiance: the air's own haze (aerial perspective) follows it. w: 1 on a frame where the
    // time was set and the sun jumped (Buffers), filled in natively.
    T_VEC4 biomeFogHeights;

    // Water as a medium for the biomes at the camera, from a converted Bedrock pack when it has one, otherwise derived
    // from the biome's vanilla water colour. Extinction: rgb per block, w 1 plus the camera's depth under water.
    // Albedo: rgb the share of the extinction that scatters, a how much sky reaches the surface of the water the camera
    // is in (0..1).
    T_VEC4 waterExtinction;
    T_VEC4 waterAlbedo;

    // x: how far Blindness or Darkness has closed in, 0..1, faded as vanilla does (in at the start, back out at the
    //    end rather than vanishing).
    // y: Darkness's pulse, 0..1, which vanilla subtracts from the lightmap to make the world blink dark.
    // z: the Volumetric Fog Strength option, 1 at 100 %.
    // w: star clarity from the camera's height and biome air, a factor on their brightness. 0 means unset and reads as
    //    1; negative means another mod draws the stars and none are drawn here.
    T_VEC4 fogControls;

    // Rain on the ground (RainExposure). x: wetness 0..1, rising with rain and drying slowly after. y: id of the
    // 512 x 512 texture of rain-blocking column heights around the camera, 0 while nothing is wet.
    T_VEC4 rainWetness;

    // The view from under water for the biomes at the camera (BiomeAmbiance). rgb: the colour it fades into, lit by
    // the sky in the shaders. a: the distance in blocks over which it fades to about a third; 0 with the Biome
    // Ambiance option off, in which case the shaders use one water for every biome.
    T_VEC4 waterFog;

    // The moon's own path (the Moon Path settings): xyz the direction towards it, which keeps the hour opposite the
    // sun's but may lean and turn apart from its path; exactly -sunDirection while it follows the sun. w unused.
    T_VEC4 moonDirection;
    // xyz: the axis the moon's path turns around, the moon's counterpart of celestialAxis. w unused.
    T_VEC4 moonAxis;
    // The Sun/Moon Rotation settings, each sprite turned around its own centre: xy (cos, sin) of the sun's angle,
    // zw the moon's; (1, 0) is vanilla's.
    T_VEC4 spriteRotation;

    // ---- The weather and the biome for shader packs (304..335), read through radiante-pt's common/pack_world.glsl;
    // radiante-pt reads the downfall, the thunder and the wetness for how hazy the air is (aerialDensityScale in
    // common/biome_haze.glsl). BiomeClimate on the Java side.
    // The biome at the camera, eased over a couple of seconds so effects fade across a border. x: its temperature,
    // y: its downfall, z: how snowy (1 where snow falls at the camera's height), w: how dry (1 where nothing falls).
    T_VEC4 biomeClimate;
    // The thunder, 0..1, as the client level's getThunderLevel (already faded in and out by the game).
    T_FLOAT thunderGradient;
    // FNV-1a hash of the biome's id ("minecraft:snowy_plains") at the camera, and of the one before it; 0 without a
    // world. biomeIdBlend: how far the change from the previous biome has come, 0..1, eased like biomeClimate.
    T_UINT biomeId;
    T_UINT previousBiomeId;
    T_FLOAT biomeIdBlend;

    // ---- The air after rain for shader packs (336..343), PackWeather on the Java side; radiante-pt reads the wetness
    // too (aerialDensityScale).
    // Iris's wetness: the rain smoothed, rising with a half-life of a minute and falling with one of twenty seconds.
    T_FLOAT wetness;
    // Seconds since the rain eased off after wetting the air: 0 while it rains, 1e6 before any rain.
    T_FLOAT rainStoppedFor;
    // ---- The body of water the camera is in (344..351), WaterBody on the Java side, eased; both 0 out of water.
    // Read by radiante-pt so that a pool looks clearer than the sea, and by packs through common/pack_world.glsl.
    // Depth: the height of the water column at the eye, floor to surface, in blocks (capped at 64).
    T_FLOAT waterBodyDepth;
    // Width: how far the water runs across at eye level, averaged over four directions, in blocks (1 for a 1x1 pool,
    // at most 49).
    T_FLOAT waterBodyWidth;

    // ---- The player for shader packs (352..383), PackPlayer on the Java side, read through
    // common/pack_world.glsl; radiante-pt reads none of it.
    // x: health, y: the flash of a hit (1 as it lands, dying away), z: food, w: air, each 0 to 1.
    T_VEC4 playerState;
    // x: speed in blocks a second, y: sprinting, z: on the ground, w: how hurt (1 - health); eased.
    T_VEC4 playerMotion;

    // ---- Interactive water and puddle ripples (384..911), WaterRipples on the Java side.
    // waterRippleControl.x: active ripple count (0..PRISM_WATER_RIPPLE_MAX), yzw: the vanilla water colour of the
    // camera's biome, eased (BiomeWater), which radiante-pt shifts the water medium from (water_medium.glsl).
    // waterRipplePos[i]: xyz position relative to the camera (blocks), w radial propagation speed (blocks/s).
    // waterRippleData[i]: x age (s), y amplitude, z max lifetime (s), w kind (0 = water surface, 1 = ground puddle).
    T_VEC4 waterRippleControl;
    T_VEC4 waterRipplePos[PRISM_WATER_RIPPLE_MAX];
    T_VEC4 waterRippleData[PRISM_WATER_RIPPLE_MAX];

    // ---- Footprints in snow, and snow and water carried off on the feet (912..3487), SnowPrints on the Java side.
    // snowPrintControl.x: how many prints there are (0..PRISM_SNOW_PRINT_MAX), yzw: unused.
    // snowPrints[i]: xyz the print's centre relative to the camera (blocks), w the walker's yaw (radians).
    // snowPrintAge[i / 4][i % 4]: how far the print has filled back in, melted or dried, 0 fresh to 1 gone, plus twice
    // its kind (SNOW_PRINT_* in rain_wetness.glsl), plus sixteen times its size in pixels.
    T_VEC4 snowPrintControl;
    T_VEC4 snowPrints[PRISM_SNOW_PRINT_MAX];
    T_VEC4 snowPrintAge[PRISM_SNOW_PRINT_MAX / 4];

    // ---- The sky a resource pack draws (3488..3535), PackSky on the Java side; read while skyType is 3 (common/pack_sky.glsl).
    // x: the id of its texture, y: pixels along a face, z: which of the pack's skies it is, so that going from one to another
    // counts as the time being set, w: how dark the world under it is meant to look, 1 for a day.
    T_VEC4 packSky;
    // rgb: the light of the sky, colour times strength, linear; a: how much of it comes from the body in the sky, whose
    // direction is sunDirection.
    T_VEC4 packSkyLight;
    // rgb: the light there is even in the shade, linear; w: how far away the world loaded ends, negative for a sky drawn in
    // pixels and not smooth.
    T_VEC4 packSkyShade;

    // ---- Hot air over lava and fire (3536..3551), HotAir on the Java side, for Heat Haze (post_heat_haze.frag). x: the id of
    // its map of columns, 0 for none; yzw: where the camera is in it, x and z wrapped round its 128 blocks.
    T_VEC4 hotAir;
};

// Per-texture lookup from an atlas texture to its PBR companions. specular, normal and rawMer are texture ids,
// negative when there is none.
struct TextureMapEntry {
    T_INT specular;
    T_INT normal;
    T_INT flag;
    T_INT rawMer; // the original MER atlas when kept; its alpha marks which texels it covers
};

struct TextureMapping {
    TextureMapEntry entries[4096];
};

#ifdef __cplusplus
} // namespace Data
} // namespace gpu
#endif

#endif
