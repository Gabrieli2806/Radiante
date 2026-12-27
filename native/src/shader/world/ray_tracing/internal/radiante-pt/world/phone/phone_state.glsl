#ifndef VPT_PHONE_STATE_GLSL
#define VPT_PHONE_STATE_GLSL

// What the passes of a phone's frame leave each other, a pixel each. Which of the images a pass only reads is told with it
// in configs.json (PHONE_..._READ): said so here, an Adreno reads them through its texture cache.
#ifdef PHONE_STATE_READ
#    define PHONE_STATE_ACCESS readonly
#else
#    define PHONE_STATE_ACCESS
#endif
#ifdef PHONE_LIGHT_READ
#    define PHONE_LIGHT_ACCESS readonly
#else
#    define PHONE_LIGHT_ACCESS
#endif
#ifdef PHONE_SOFT_READ
#    define PHONE_SOFT_ACCESS readonly
#else
#    define PHONE_SOFT_ACCESS
#endif
#ifdef PHONE_SHADE_READ
#    define PHONE_SHADE_ACCESS readonly
#else
#    define PHONE_SHADE_ACCESS
#endif
#ifdef PHONE_FRAME_READ
#    define PHONE_FRAME_ACCESS readonly
#else
#    define PHONE_FRAME_ACCESS
#endif

layout(set = 5, binding = 56, rgba32ui) uniform PHONE_STATE_ACCESS uimage2DArray phoneStateImage;
const int PHONE_HIT = 0;      // what the ray under way met (phoneHitOf); nothing: 0
const int PHONE_RAY = 1;      // that ray: where it starts and, packed, where it goes
const int PHONE_VIEW = 2;     // how far the camera's view has come (PhoneView)
const int PHONE_MIRROR = 3;   // the ray to what water, glass or metal shows reflected
const int PHONE_OUTLINE = 3;  // and once that is done with, the shapes of glowing entities (outline.comp)
const int PHONE_SURFACE = 4;  // the surface seen: its place and, packed, how its face stands
const int PHONE_MATERIAL = 5; // and what it is made of

layout(set = 5, binding = 57, rgba16f) uniform PHONE_LIGHT_ACCESS image2DArray phoneLightImage;
const int PHONE_SHOWN = 0;  // what is in the picture as it is: glow, sky, reflections, what the view passed
const int PHONE_SUN = 1;    // the sun's light on the surface seen, with its colour, as if nothing stood in it; a: how far
                            // off what does is, 0 for nothing, below -1 for glass that colours it; -1 where no surface is
const int PHONE_WEIGHT = 2; // how much of the mirror ray's light is seen

// The light that takes a denoiser (lamps and one bounce), without the surface's colour. A cell of it is two by two pixels, or
// one where the player has it worked out for each (FLUX_FULL_LIGHT).
#if FLUX_FULL_LIGHT
#    define PHONE_SOFT_SCALE 1
#else
#    define PHONE_SOFT_SCALE 2
#endif
layout(set = 5, binding = 59, rgba16f) uniform PHONE_SOFT_ACCESS image2DArray phoneSoftImage;
const int PHONE_SOFT_NEW = 0;       // this frame's, a: 1 where there is a surface
const int PHONE_SOFT_PLACE = 1;     // xyz: where it is, from the camera; w: which way its face looks, packed (phonePackPlace)
const int PHONE_SOFT_A = 2;         // under work: rgb, and over how many frames
const int PHONE_SOFT_B = 3;
const int PHONE_SOFT_BEFORE = 4;    // last frame's
const int PHONE_SOFT_BEFORE_AT = 5; // and its places
// The last few frames' mean, this frame's and last frame's by turns, a: of the square of its brightness. It tells soon where
// the light of many frames is not true any more (settle.comp).
int phoneSoftSoon(uint frame) { return 6 + int(frame & 1u); }

// A quarter as wide and as high, or half (PHONE_SHADE_TILE): how much of the sun gets to every four by four pixels, this frame's and last frame's by
// turns (sun_edge.comp). a: over how many frames, and how far off what stands in it is; -1 where no surface is.
layout(set = 5, binding = 63, rgba16f) uniform PHONE_SHADE_ACCESS image2DArray phoneShadeImage;
int phoneShadeTurn(uint frame) { return int(frame & 1u); }
const int PHONE_SHADE_SMOOTH = 2; // and this frame's as the picture takes it (sun_smooth.comp)
#if FLUX_FULL_LIGHT
#    define PHONE_SHADE_TILE 2
#else
#    define PHONE_SHADE_TILE 4
#endif
ivec2 phoneShadePixel(ivec2 tile, ivec2 size) { return min(tile * PHONE_SHADE_TILE + PHONE_SHADE_TILE / 2, size - 1); }
// 1 to 16 frames, and in steps of a fourteenth a sixteenth of a block to 512.
float phonePackShade(float looks, float off) {
    return floor(looks + 0.5) - 1.0 + 16.0 * floor(clamp(log2(max(off, 0.0625)) + 4.0, 0.0, 13.0) * (127.0 / 13.0) + 0.5);
}
float phoneShadeLooks(float packed_) { return mod(packed_, 16.0) + 1.0; }
float phoneShadeOff(float packed_) { return exp2(floor(packed_ / 16.0) * (13.0 / 127.0) - 4.0); }

// What is the same for the whole picture (world/phone/frame.comp).
layout(set = 5, binding = 58, rgba32f) uniform PHONE_FRAME_ACCESS image2D phoneFrameImage;

// What of the sun's light gets to a surface, by PHONE_SUN's a. The tint of glass is kept in eleven bits, by its root: the
// little green left of a red pane counts.
const float PHONE_NO_SUN = -1.0;
float phonePackSunTint(vec3 tint) {
    if (all(greaterThan(tint, vec3(0.97)))) { return 0.0; }
    uvec3 steps = uvec3(sqrt(clamp(tint, vec3(0.0), vec3(1.0))) * vec3(15.0, 15.0, 7.0) + 0.5);
    return -2.0 - float(steps.r | (steps.g << 4u) | (steps.b << 8u));
}
vec3 phoneSunShare(float kept) {
    if (kept > 0.0 || kept == PHONE_NO_SUN) { return vec3(0.0); }
    if (kept == 0.0) { return vec3(1.0); }
    uint steps = uint(-kept - 1.5);
    vec3 root = vec3(steps & 15u, (steps >> 4u) & 15u, (steps >> 8u) & 7u) / vec3(15.0, 15.0, 7.0);
    return root * root;
}

uint phonePackNormal(vec3 normal) { return packSnorm2x16(octEncode(normal)); }
vec3 phoneUnpackNormal(uint packed_) { return octDecode(unpackSnorm2x16(packed_)); }

// Shares of light, 0 to 1.
uint phonePackShare(vec3 share) {
    uvec3 steps = uvec3(clamp(share, vec3(0.0), vec3(1.0)) * vec3(2047.0, 2047.0, 1023.0) + 0.5);
    return steps.r | (steps.g << 11u) | (steps.b << 22u);
}
vec3 phoneUnpackShare(uint packed_) {
    return vec3(packed_ & 2047u, (packed_ >> 11u) & 2047u, packed_ >> 22u) / vec3(2047.0, 2047.0, 1023.0);
}

// ---- What a ray met

struct PhoneHit {
    float t;
    uint instance;
    uint geometry; // getGeometryBufferIndex
    uint primitive;
    vec3 bary;
};

const uint PHONE_THROUGH = 0x80000000u; // in the primitive: a face the view may go on through

PhoneHit phoneHitOf(uvec4 record) {
    PhoneHit hit;
    hit.t = uintBitsToFloat(record.x);
    hit.instance = record.y >> 10u;
    hit.geometry = getGeometryBufferIndex(hit.instance, record.y & 1023u);
    hit.primitive = record.z & ~PHONE_THROUGH;
    vec2 at = unpackUnorm2x16(record.w);
    hit.bary = vec3(1.0 - at.x - at.y, at);
    return hit;
}

// ---- The camera's view

const uint PHONE_RAY_WAITS = 1u;    // its ray is not traced yet
const uint PHONE_IN_WATER = 2u;
const uint PHONE_CROSSED_CLOUD = 4u;
const uint PHONE_ON_HAND = 8u;      // it ends on what the player holds
const uint PHONE_IN_BOAT = 16u;     // past the water patch of a boat: the water inside is not there
const uint PHONE_MIRRORS = 32u;     // there is a mirror ray
const uint PHONE_MIRROR_SKY = 64u;  // which met nothing
const uint PHONE_SEEN = 128u;       // it ends on a surface, not in the sky
const uint PHONE_OWN_COLOURS = 256u; // shown in its own colours, whatever the light
const uint PHONE_PAST_GLASS = 512u;  // it went through glass, ice, slime or honey
const uint PHONE_PORTAL = 1024u;     // it ends on an End portal or gateway
const uint PHONE_WATER_ENDS = 2048u; // the water it is in ends before what it met (PHONE_SURFACE, x: where)
const uint PHONE_PAST_WATER = 4096u; // it went into water, or through some
const uint PHONE_CHANGES = 8192u;    // it went through something that is another picture every frame: smoke, rain, a beam
const uint PHONE_STARTS_OVER = 16384u; // a flame: nothing of the frames before is of any use
const uint PHONE_PASSES_SHIFT = 16u; // how many faces it went through

struct PhoneView {
    vec3 through;    // what of the light behind gets here
    float travelled;
    float first;     // how far off the first water or portal it went through is; glass before any: that, negative; or 0
    uint water;      // the tint of the water it is in, and how open to the sky that is
    uint flags;
};

PhoneView phoneLoadView(ivec2 pixel) {
    uvec4 stored = imageLoad(phoneStateImage, ivec3(pixel, PHONE_VIEW));
    vec2 far = unpackHalf2x16(stored.y);
    return PhoneView(phoneUnpackShare(stored.x), far.x, far.y, stored.z, stored.w);
}
#ifndef PHONE_STATE_READ
void phoneStoreView(ivec2 pixel, PhoneView view) {
    imageStore(phoneStateImage, ivec3(pixel, PHONE_VIEW),
               uvec4(phonePackShare(view.through), packHalf2x16(vec2(view.travelled, view.first)), view.water, view.flags));
}
#endif

// ---- The camera's rays

const float PHONE_FAR = 2304.0;
// How far light is gathered from; what lies beyond counts as sky.
#ifndef PHONE_BOUNCE_REACH
#    define PHONE_BOUNCE_REACH 192.0
#endif

vec3 phoneEye() { return worldUBO.cameraEffectedViewMatInv[3].xyz; }

// The camera's ray through a pixel, and how much wider the pixel gets with every block. The hand has a field of view of
// its own (world/main/main_primary.glsl).
vec3 phoneCameraRay(vec2 pixelCenter, vec2 resolution, bool hand) {
    vec4 near = worldUBO.cameraProjMatInv * vec4(pixelCenter / resolution * 2.0 - 1.0, 0.0, 1.0);
    vec3 at = near.xyz / near.w;
    if (hand && worldUBO.handFovScale > 0.0) { at.xy *= worldUBO.handFovScale; }
    return normalize(mat3(worldUBO.cameraEffectedViewMatInv) * at);
}
float phoneConeSpread(vec2 resolution) {
    return max(1.0 / (abs(worldUBO.cameraProjMat[0][0]) * resolution.x), 1.0 / (abs(worldUBO.cameraProjMat[1][1]) * resolution.y));
}

// Whether Photo Mode's lens is on (WorldUBO.cameraLens). camera.comp then sends each pixel's ray from a point of the lens, and
// writes it down as PHONE_RAY for the passes after it.
bool phoneLens() { return worldUBO.cameraLens.x > 1e-5; }

// The ray the view is on: the camera's own until water bent it.
void phoneViewRay(ivec2 pixel, vec2 resolution, uint flags, out vec3 origin, out vec3 direction) {
    if ((flags >> PHONE_PASSES_SHIFT) == 0u && !phoneLens()) {
        origin = phoneEye();
        direction = phoneCameraRay(vec2(pixel) + 0.5 + worldUBO.cameraJitter, resolution, (flags & PHONE_ON_HAND) != 0u);
        return;
    }
    uvec4 ray = imageLoad(phoneStateImage, ivec3(pixel, PHONE_RAY));
    origin = uintBitsToFloat(ray.xyz);
    direction = phoneUnpackNormal(ray.w);
}

// A point of the unit square for one use at a pixel, which moves evenly over it from frame to frame.
vec2 phoneNoise(ivec2 pixel, uint use) {
    uint hash = xxhash32(uvec3(uvec2(pixel), 0x9E3779B9u * (use + 1u)));
    return fract(vec2(hash & 0xFFFFu, hash >> 16u) / 65536.0 +
                 float(worldUBO.frameCounter & 1023u) * vec2(0.7548776662, 0.5698402910));
}

// As above, and any four by four pixels next to each other share the square evenly out among them: what is averaged over
// them comes out smooth. `use` 0 keeps one order for the whole picture, so that this holds wherever the sixteen start.
vec2 phoneEvenNoise(ivec2 at, uint use) {
#if FLUX_RAW_LIGHT
    // Ray Reconstruction takes any order in the noise for part of the picture: a shadow's soft edge came out in stripes.
    uint chance = xxhash32(uvec3(uvec2(at), worldUBO.seed + 0x9E3779B9u * use));
    return vec2(chance & 0xFFFFu, chance >> 16u) / 65536.0;
#else
    uvec2 place = uvec2(at) & 3u;
    uint apart = place.x ^ place.y;
    // Its turn of sixteen, those side by side far apart (Bayer's order), and that turned round: Hammersley's points.
    uint turn = ((apart & 1u) << 3u) | ((place.y & 1u) << 2u) | (apart & 2u) | (place.y >> 1u);
    vec2 even = (vec2(turn, bitfieldReverse(turn) >> 28u) + 0.5) / 16.0;
    if (use != 0u) {
        uint hash = xxhash32(uvec3(uvec2(at) >> 2u, 0x9E3779B9u * use));
        even += vec2(hash & 0xFFFFu, hash >> 16u) / 65536.0;
    }
    return fract(even + float(worldUBO.frameCounter & 1023u) * vec2(0.7548776662, 0.5698402910));
#endif
}

// The pixel of a two by two block whose light is worked out this frame: each in its turn.
ivec2 phoneSoftPixel(ivec2 cell) {
#if PHONE_SOFT_SCALE == 1
    return cell;
#else
    uint turn = (worldUBO.frameCounter + uint(cell.x) + 2u * uint(cell.y)) & 3u;
    return cell * 2 + ivec2(turn & 1u, ((turn >> 1u) ^ turn) & 1u);
#endif
}
ivec2 phoneSoftSize() { return (imageSize(outputImage) + PHONE_SOFT_SCALE - 1) / PHONE_SOFT_SCALE; }

#endif // VPT_PHONE_STATE_GLSL
