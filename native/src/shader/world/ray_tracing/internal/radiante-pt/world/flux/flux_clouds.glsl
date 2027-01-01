#ifndef VPT_FLUX_CLOUDS_GLSL
#define VPT_FLUX_CLOUDS_GLSL

// The volumetric clouds (Clouds: Volumetric): what the passes that march them leave the others. The march is the path
// tracer's own (common/volumetric_cloud_impl.glsl). There every ray that ends in the sky does it, for every pixel; here it is
// done three times for the whole picture, each in small parts, and the rest look it up:
// - the camera's sky, half as wide and as high, a quarter of it a frame and the rest from the frames before (clouds.comp);
// - the sky all round, for what is seen in water, mirrors and through what bends the view (clouds.comp, FLUX_DOME);
// - how much of the sun or moon gets through to the ground, on a map of it (cloud_shade.comp).
// None of these passes runs, and the images are a pixel each, with any other clouds.

// rgb: the light of the clouds; a: how much of the sky behind them shows, -1 where it is not known. This frame's, last
// frame's by turns.
#ifdef FLUX_CLOUDS_READ
#    define FLUX_CLOUDS_ACCESS readonly
#else
#    define FLUX_CLOUDS_ACCESS
#endif
layout(set = 5, binding = 8, rgba16f) uniform FLUX_CLOUDS_ACCESS image2DArray fluxCloudsImage;
layout(set = 5, binding = 10) uniform sampler2D fluxCloudDome;
layout(set = 5, binding = 12) uniform sampler2D fluxCloudShade;

bool fluxCloudy() {
    return VPT_CLOUD_MODE == 2u && worldUBO.skyType == 1 && skyUBO.cameraSubmersionType != 0 && skyUBO.cameraSubmersionType != 2;
}

int fluxCloudTurn(uint frame) { return int(frame & 1u); }
ivec2 fluxCloudCells() { return (fluxSize() + 1) / 2; }
ivec2 fluxCloudCellsBefore() { return (fluxSizeBefore() + 1) / 2; }

// The upper half of all directions on a square and back, evenly: x and z turned by an eighth, their sizes added up to one.
vec2 fluxDomeAt(vec3 direction) {
    direction.y = max(direction.y, 0.0);
    direction /= max(abs(direction.x) + direction.y + abs(direction.z), 1e-6);
    return vec2(direction.x + direction.z, direction.x - direction.z) * 0.5 + 0.5;
}
vec3 fluxDomeWay(vec2 at) {
    at = at * 2.0 - 1.0;
    vec2 flat_ = vec2(at.x + at.y, at.x - at.y) * 0.5;
    return normalize(vec3(flat_.x, max(1.0 - abs(flat_.x) - abs(flat_.y), 0.0), flat_.y));
}
vec4 fluxDomeClouds(vec3 direction) {
    vec4 clouds = textureLod(fluxCloudDome, fluxDomeAt(direction), 0.0);
    return finiteVec3(clouds.rgb) && clouds.a >= 0.0 && clouds.a <= 1.0 ? clouds : vec4(0.0, 0.0, 0.0, 1.0);
}

// The map of the clouds' shadow: where a ray to the sun or moon comes up to the clouds' lower side, in cells that stay where
// they are in the world and go round as the camera moves. All of a ray's points have the same shadow, but for those between
// the clouds.
const float FLUX_SHADE_CELL = 64.0;
const int FLUX_SHADE_CELLS = 128;
float fluxCloudVisible(vec3 position, vec3 direction) {
    if (VPT_CLOUD_MODE != 2u || VPT_VOLUMETRIC_CLOUD_CAST_SHADOW == 0 || worldUBO.skyType != 1 || direction.y < 0.06) { return 1.0; }
    float height = position.y + float(worldUBO.cameraPos.y);
    vec2 at = position.xz + direction.xz * ((VPT_VOLUMETRIC_CLOUD_BOTTOM_HEIGHT - height) / direction.y);
    float around = FLUX_SHADE_CELL * float(FLUX_SHADE_CELLS);
    vec2 place = fract((mod(vec2(worldUBO.cameraPos.xz), around) + mod(at, around)) / around);
    float visible = clamp(textureLod(fluxCloudShade, place, 0.0).r, 0.0, 1.0);
    float above = clamp((height - VPT_VOLUMETRIC_CLOUD_BOTTOM_HEIGHT) /
                            max(VPT_VOLUMETRIC_CLOUD_TOP_HEIGHT - VPT_VOLUMETRIC_CLOUD_BOTTOM_HEIGHT, 1.0), 0.0, 1.0);
    return mix(visible, 1.0, above);
}

#endif // VPT_FLUX_CLOUDS_GLSL
