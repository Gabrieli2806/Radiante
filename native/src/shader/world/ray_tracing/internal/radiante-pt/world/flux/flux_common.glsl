#ifndef VPT_FLUX_COMMON_GLSL
#define VPT_FLUX_COMMON_GLSL

// The scene and the shared functions the passes of Flux's frame use (flux_pass.glsl). The look comes from the same
// functions the PC's shaders use (sun, block lights, glow, water, sky, fog).

#include "common/shared.hpp"
#include "util/address.glsl"
#include "util/disney.glsl"
#include "util/alpha_mode.glsl"
#include "util/text_mode.glsl"
#include "util/labpbr.glsl"
#include "util/random.glsl"
#include "util/ray_cone.glsl"
#include "util/ray.glsl"
#include "util/sampling_helpers.glsl"
#include "util/util.glsl"
#include "util/numeric.glsl"
#include "common/constants.glsl"
#include "common/homogeneous_medium.glsl"
#include "common/bedrock_solar_brdf.glsl"

// The ray state the shared functions read (whether a ray is the camera's, its random numbers).
MainRay mainRay;

#include "pt/pt_bindings.glsl"

layout(set = 0, binding = 0) uniform sampler2D textures[];

layout(set = 1, binding = 2) readonly buffer IndexBufferAddr {
    GpuAddress addrs[];
}
indexBufferAddrs;

layout(set = 1, binding = 3) readonly buffer LastIndexBufferAddr {
    GpuAddress addrs[];
}
lastIndexBufferAddrs;

layout(set = 1, binding = 6) readonly buffer LastPositionBufferAddr {
    GpuAddress addrs[];
}
lastPositionBufferAddrs;

layout(set = 1, binding = 7) readonly buffer TextureMappingBuffer {
    TextureMapping mapping;
};

layout(set = 1, binding = 8) readonly buffer LastObjToWorldMat {
    mat4 mat[];
}
lastObjToWorldMats;

// The kind of each geometry, by getGeometryBufferIndex (WorldPrepare::HitGroupTable), as a FLUX_GROUP_ value.
layout(set = 1, binding = 10) readonly buffer HitGroupBuffer {
    uint groups[];
}
hitGroups;

// The first entity's instance, then how each entity stands this frame. The sections before them are never turned, and for
// them last frame's transform is this frame's.
layout(set = 1, binding = 11) readonly buffer EntityTransforms {
    uvec4 firstEntity;
    uvec4 unused[3];
    mat4 objectToWorld[];
}
entityTransforms;

layout(std430, buffer_reference, buffer_reference_align = 4) readonly buffer IndexBuffer {
    uint indices[];
};


// The part of its images a frame is traced in (traced_size.hpp), which may be another from one frame to the next, and what it
// was a frame ago: whatever is looked up in last frame's images is looked up in that.
ivec2 fluxSize() { return ivec2(worldUBO.tracedSize.xy); }
ivec2 fluxSizeBefore() { return lastWorldUBO.tracedSize.x > 0.0 ? ivec2(lastWorldUBO.tracedSize.xy) : fluxSize(); }
// A place in the picture, in pixels: where it is in last frame's.
vec2 fluxInLast(vec2 at) { return at * (vec2(fluxSizeBefore()) / vec2(fluxSize())); }

#include "util/vertex.glsl"
#include <radiante/v1/surface.glsl>
#include "common/weather_layer.glsl"
#include "common/block_light_data.glsl"
#include "common/cast_light.glsl"
#include "common/light_grid.glsl"
#include "hooks/water_waves.glsl"
#include "common/bedrock_water.glsl"
#include "common/fft_water.glsl"
#include "common/celestial_light.glsl"
#include "common/biome_haze.glsl"
#include "common/lava_look.glsl"
#include "common/seamless_glass.glsl"
#include "pt/pt_fog.glsl"
#include "hooks/fog.glsl"
#include "common/fog_medium.glsl"
#include "common/froxel_fog.glsl"
#include "common/fog_march.glsl"

// The groups, numbered as world_prepare.cpp numbers their names (kRayQueryGroups).
const uint FLUX_GROUP_DEFAULT = 0u;
const uint FLUX_GROUP_CLOUDS = 1u;
const uint FLUX_GROUP_END_GATEWAY = 2u;
const uint FLUX_GROUP_END_PORTAL = 3u;
const uint FLUX_GROUP_WATER_MASK = 4u;
const uint FLUX_GROUP_NO_REFLECT = 5u;
const uint FLUX_GROUP_TEXT = 6u;
const uint FLUX_GROUP_TRANSPARENT_ONLY = 7u;
bool fluxIsPortal(uint group) { return group == FLUX_GROUP_END_PORTAL || group == FLUX_GROUP_END_GATEWAY; }

// What a ray is for: what the camera sees, light gathered for a surface, or whether a light is in sight.
const uint FLUX_FOR_VIEW = 0u;
const uint FLUX_FOR_LIGHT = 1u;
const uint FLUX_FOR_SHADOW = 2u;
// The last ray of a view that went through all the faces it may: what more could be seen through is not there for it.
const uint FLUX_FOR_VIEW_END = 3u;
// What falls in front of the view, rain and snowflakes: it sees nothing else and stops at nothing.
const uint FLUX_FOR_FALL = 4u;

#endif // VPT_FLUX_COMMON_GLSL
