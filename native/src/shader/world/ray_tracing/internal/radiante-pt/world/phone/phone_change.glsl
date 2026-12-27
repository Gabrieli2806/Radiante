#ifndef VPT_PHONE_CHANGE_GLSL
#define VPT_PHONE_CHANGE_GLSL

// Where the world's light changed a moment ago (WorldUBO.lightChanges): a block placed or broken, a door, a lamp, the time
// set. Light kept there from before is wrong, and left to fade it stayed for a second or two after its lamp was gone.

// How many frames ago a lamp near a place changed, or the hour (x), and any block (y); many where none did.
//
// The two are not the same. Without its lamp all the light of a room is wrong. A block changes some of it at the most, and none
// where it is water that runs, a crop or a door in the next house: light thrown away for that left the room with noise, and
// brighter for a second by what stands in for it, at every block that was placed.
const float PHONE_LAMPS_REACH = 20.0; // chunks.cpp: kBlocksReach is under it, kLampsReach over
vec2 phoneChangedAgo(vec3 position) {
    vec2 ago = vec2(65536.0);
    [[dont_unroll]] for (int i = 0; i < 4; i++) {
        vec4 change = worldUBO.lightChanges[i];
        float reach = floor(change.w / 256.0);
        float age = change.w - 256.0 * reach;
        if (age < 255.0 && distance(position, change.xyz) < reach) {
            ago = min(ago, vec2(reach > PHONE_LAMPS_REACH ? age : 65536.0, age));
        }
    }
    return ago;
}

// Whether the time was set just now: nothing of the light kept is of any use.
bool phoneTimeSet() { return worldUBO.lightChanges[3].w >= 256.0 && mod(worldUBO.lightChanges[3].w, 256.0) < 1.0; }

#endif // VPT_PHONE_CHANGE_GLSL
