#ifndef VPT_PHONE_CHANGE_GLSL
#define VPT_PHONE_CHANGE_GLSL

// Where the world's light changed a moment ago (WorldUBO.lightChanges): a block placed or broken, a door, a lamp, the time
// set. Light kept there from before is wrong, and left to fade it stayed for a second or two after its lamp was gone.

// How many frames ago the light at a place changed; many where it did not.
float phoneChangedAgo(vec3 position) {
    float ago = 65536.0;
    [[dont_unroll]] for (int i = 0; i < 4; i++) {
        vec4 change = worldUBO.lightChanges[i];
        float reach = floor(change.w / 256.0);
        float age = change.w - 256.0 * reach;
        if (age < 255.0 && distance(position, change.xyz) < reach) { ago = min(ago, age); }
    }
    return ago;
}

// Whether the time was set just now: nothing of the light kept is of any use.
bool phoneTimeSet() { return worldUBO.lightChanges[3].w >= 256.0 && mod(worldUBO.lightChanges[3].w, 256.0) < 1.0; }

#endif // VPT_PHONE_CHANGE_GLSL
