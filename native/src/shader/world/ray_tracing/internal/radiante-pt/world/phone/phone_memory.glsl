#ifndef VPT_PHONE_MEMORY_GLSL
#define VPT_PHONE_MEMORY_GLSL

// What light the faces of the world get, as the picture has shown it. A ray that gathers light mostly meets what is not in
// the picture, and Minecraft's own light says too much of it indoors: a room with a window has nearly the sky's full level
// by the wall behind it, and its corners came out eight times as bright as on the PC. So what a face was seen to get is kept
// where it is in the world, by the block before it and the way it looks (remember.comp), and the ray finds it there. It is
// kept as a share of what Minecraft's light says, so that it stays right as the day goes by, and twice: for every block, and
// for four by four by four of them, for the faces next to those seen. Needs phone_light.glsl.

#ifdef PHONE_MEMORY_READ
#    define PHONE_MEMORY_ACCESS readonly
#else
#    define PHONE_MEMORY_ACCESS
#endif
layout(set = 5, binding = 63, rgba16f) uniform PHONE_MEMORY_ACCESS image3D phoneMemoryImage;
const ivec3 PHONE_MEMORY_CELLS = ivec3(64, 32, 64);
const int PHONE_MEMORY_BLOCKS = 0;
const int PHONE_MEMORY_ROOMS = 1;  // four blocks wide
const float PHONE_MEMORY_LOOKS = 31.0;

// Where a face's light is kept. The grid goes round as the camera moves on; which round it is in is kept beside the light.
struct PhoneMemory {
    ivec3 texel;
    float round_;
};

// `anyWay`: whichever way the faces there look.
PhoneMemory phoneMemoryOf(vec3 position, vec3 face, int level, bool anyWay) {
    ivec3 cell = ivec3(floor(position + vec3(worldUBO.cameraPos.xyz) + face * 0.3)) >> (2 * level);
    vec3 along = abs(face);
    int way = along.x >= along.y && along.x >= along.z ? (face.x > 0.0 ? 1 : 0) :
              along.y >= along.z ? (face.y > 0.0 ? 3 : 2) : (face.z > 0.0 ? 5 : 4);
    if (anyWay) { way = 6; }
    ivec3 rounds = (cell >> ivec3(6, 5, 6)) & 3;
    ivec3 at = cell & (PHONE_MEMORY_CELLS - 1);
    return PhoneMemory(ivec3(at.x, at.y + way * PHONE_MEMORY_CELLS.y, at.z + level * PHONE_MEMORY_CELLS.z),
                       float(rounds.x + 4 * rounds.y + 16 * rounds.z) * (PHONE_MEMORY_LOOKS + 1.0));
}

// The share kept, and over how many looks: none where nothing was seen yet.
vec4 phoneMemoryLoad(PhoneMemory memory) {
    vec4 kept = imageLoad(phoneMemoryImage, memory.texel);
    float looks = kept.a - memory.round_;
    return looks >= 1.0 && looks <= PHONE_MEMORY_LOOKS && finiteVec3(kept.rgb) ? vec4(kept.rgb, looks) : vec4(0.0);
}
#ifndef PHONE_MEMORY_READ
void phoneMemoryAdd(PhoneMemory memory, vec3 share) {
    vec4 kept = phoneMemoryLoad(memory);
    float looks = min(kept.a + 1.0, PHONE_MEMORY_LOOKS);
    imageStore(phoneMemoryImage, memory.texel, vec4(mix(kept.rgb, share, 1.0 / looks), memory.round_ + looks));
}
#endif

// What Minecraft's light makes of a face, as one number to hold what was seen against. Never nothing: in the dark, too, a
// face may have been seen to get some.
float phoneMemoryScale(vec3 guess) {
    return luminance709(guess) + 0.02 * luminance709(g_skyLight + g_sunLight * INV_PI) + 1e-6;
}

// The light a face gets that is not in the picture, met by a ray from `from`. Where nothing near it was ever seen it gets
// as much less than Minecraft says as the faces round `from` do, unless it lies open to the sky.
vec3 phoneRememberedLight(PhoneSurface s, vec3 from) {
    vec3 guess = phoneAmbient(s) + phoneSunGuess(s);
    if (g_waterAround.b >= 0.0) { return guess; }
    vec4 kept = phoneMemoryLoad(phoneMemoryOf(s.position, s.face, PHONE_MEMORY_BLOCKS, false));
    if (kept.a == 0.0) { kept = phoneMemoryLoad(phoneMemoryOf(s.position, s.face, PHONE_MEMORY_ROOMS, false)); }
    if (kept.a == 0.0) { kept = phoneMemoryLoad(phoneMemoryOf(s.position, s.face, PHONE_MEMORY_ROOMS, true)); }
    if (kept.a > 0.0) { return kept.rgb * phoneMemoryScale(guess); }
    kept = phoneMemoryLoad(phoneMemoryOf(from, vec3(0.0), PHONE_MEMORY_ROOMS, true));
    float share = kept.a > 0.0 ? min(luminance709(kept.rgb), 1.0) : 1.0;
    return guess * mix(share, 1.0, smoothstep(0.86, 1.0, s.light.y));
}

#endif // VPT_PHONE_MEMORY_GLSL
