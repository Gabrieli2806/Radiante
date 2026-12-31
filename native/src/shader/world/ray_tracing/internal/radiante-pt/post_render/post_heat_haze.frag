#version 460
#extension GL_GOOGLE_include_directive : require
#extension GL_EXT_nonuniform_qualifier : require

// Heat Haze: the hot air over lava and fire bends what is seen through it. The finished picture is read a little beside
// where it would be, by a noise that rises with the air, so it costs no ray. post_copy_ldr_to_post_motion has put the
// picture in post_motion.
//
// Where the air is hot comes from a map of the columns round the camera (HotAir on the Java side, skyUBO.hotAir). The
// camera's ray is followed from column to column up to what it hits.

#include "common/shared.hpp"

layout(set = 0, binding = 0) uniform sampler2D textures[];
layout(set = 1, binding = 0) uniform WorldUniform {
    WorldUBO worldUBO;
};
layout(set = 1, binding = 1) uniform SkyUniform {
    SkyUBO skyUBO;
};
layout(set = 3, binding = 1) uniform sampler2D postFirstHitDepth;
layout(set = 4, binding = 4) uniform sampler2D hazeInput;

layout(location = 0) in vec2 fragTexCoord;
layout(location = 0) out vec4 outColor;

// The map is 128 columns wide; past this it may not have been read yet.
const float HAZE_REACH = 48.0;
// How far the picture moves, in blocks at hot air two blocks away, and the length of hot air that takes to do it in full.
const float HAZE_SHIFT = 0.055;
const float HAZE_FULL = 5.0;
// Minecraft's look: all of one sixteenth of a block moves alike.
const float HAZE_PIXELS = 16.0;

float hazeHash(vec3 cell) {
    cell = fract(cell * vec3(0.1031, 0.1030, 0.0973));
    cell += dot(cell, cell.yxz + 33.33);
    return fract((cell.x + cell.y) * cell.z);
}

float hazeNoise(vec3 at) {
    vec3 cell = floor(at);
    vec3 f = at - cell;
    f = f * f * (3.0 - 2.0 * f);
    vec4 low = vec4(hazeHash(cell), hazeHash(cell + vec3(1, 0, 0)), hazeHash(cell + vec3(0, 1, 0)), hazeHash(cell + vec3(1, 1, 0)));
    vec4 high = vec4(hazeHash(cell + vec3(0, 0, 1)), hazeHash(cell + vec3(1, 0, 1)), hazeHash(cell + vec3(0, 1, 1)), hazeHash(cell + vec3(1, 1, 1)));
    vec4 z = mix(low, high, f.z);
    vec2 y = mix(z.xy, z.zw, f.y);
    return mix(y.x, y.y, f.x) * 2.0 - 1.0;
}

// How far along the ray of a pixel (viewZ: its direction's share along the view) the picture's surface is.
float hazeSurface(vec2 uv, float viewZ) {
    return abs(texture(postFirstHitDepth, uv).r) / max(viewZ, 0.05);
}

void main() {
    vec4 color = texture(hazeInput, fragTexCoord);
    outColor = color;
    uint map = uint(skyUBO.hotAir.x);
    if (map == 0u) { return; }

    vec4 near = worldUBO.cameraProjMatInv * vec4(fragTexCoord * 2.0 - 1.0, 0.0, 1.0);
    vec3 view = normalize(near.xyz / near.w);
    vec3 ray = mat3(worldUBO.cameraEffectedViewMatInv) * view;
    vec3 eye = skyUBO.hotAir.yzw;
    float surface = hazeSurface(fragTexCoord, abs(view.z));
    float end = min(surface, HAZE_REACH);

    // Kept off zero: a ray straight along an axis never leaves its column the other way.
    vec2 flat_ = mix(ray.xz, vec2(1.0e-4), lessThan(abs(ray.xz), vec2(1.0e-4)));
    float t = 0.0;
    float heat = 0.0;
    float middle = 0.0;
    float first = end;
    for (int i = 0; i < 64 && t < end; i++) {
        vec2 at = eye.xz + flat_ * (t + 1.0e-3);
        vec4 column = round(texelFetch(textures[nonuniformEXT(map)], ivec2(floor(at)) & 127, 0) * 255.0);
        float size = column.a > 0.0 ? 1.0 : 4.0;
        vec2 corner = floor(at / size) * size + size * step(vec2(0.0), flat_);
        vec2 leave = (corner - eye.xz) / flat_;
        float to = min(max(min(leave.x, leave.y), t + 1.0e-3), end);
        if (column.b > 0.0) {
            float bottom = column.r + column.g * 256.0 - 1024.0 + 0.9;
            float rise = column.b / 8.0;
            float y0 = (eye.y + ray.y * t - bottom) / rise;
            float y1 = (eye.y + ray.y * to - bottom) / rise;
            if (max(y0, y1) > 0.0 && min(y0, y1) < 1.0) {
                // Hottest at the bottom, gone at the top: taken at the middle of the part of the way that is in it.
                float a = clamp(y0, 0.0, 1.0);
                float b = clamp(y1, 0.0, 1.0);
                float inside = abs(y1 - y0) > 1.0e-4 ? abs(b - a) / abs(y1 - y0) : 1.0;
                float amount = inside * (to - t) * (1.0 - 0.5 * (a + b));
                heat += amount;
                middle += amount * 0.5 * (t + to);
                first = min(first, t);
            }
        }
        t = to;
    }
    if (heat <= 0.0) { return; }

    middle = max(middle / heat, 0.5);
    float strength = (1.0 - exp(-heat * 3.0 / HAZE_FULL)) * (1.0 - smoothstep(0.7, 1.0, middle / HAZE_REACH));
    // The noise in the place of the air, so that it stays there as the camera moves, and rising.
    vec3 place = floor((eye + ray * middle) * HAZE_PIXELS) / HAZE_PIXELS;
    float time = worldUBO.windTime;
    // Wider and longer waves farther away, by the root of the distance: of one size in the world they were a pixel at the
    // other shore of a lake, and not seen.
    float grown = sqrt(max(middle * 0.5, 1.0));
    vec3 wave = place * vec3(3.0, 2.0, 3.0) / grown - vec3(0.0, time * 2.2, 0.0);
    vec2 bend = vec2(hazeNoise(wave), 0.5 * hazeNoise(wave.zyx * 1.3 + 17.0)) * HAZE_SHIFT * grown * strength;
    vec2 scale = abs(vec2(worldUBO.cameraProjMat[0][0], worldUBO.cameraProjMat[1][1])) * 0.5 / middle;
    vec2 source = clamp(fragTexCoord + bend * scale, vec2(0.0), vec2(1.0));
    // What stands before the hot air is not seen through it: its edge would be smeared into the air behind.
    if (hazeSurface(source, abs(view.z)) < first) { return; }
    outColor = vec4(texture(hazeInput, source).rgb, color.a);
}
