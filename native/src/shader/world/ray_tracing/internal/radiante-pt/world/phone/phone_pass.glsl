// The start of every compute shader of a phone's frame (configs.json, "ray_query").
//
// A phone's GPU has ray queries and no ray tracing pipelines, so the frame is made of compute shaders that trace for
// themselves. They are many and small on purpose. The whole of world.rgen in one shader came to 180 000 instructions, and
// Adreno's compiler (Snapdragon 8 Elite) could not take it: a loop of eight steps counted to thousands. A path tracer
// of 30 000 written for it came out right and took 320 ms a frame at 840x360: it used every register there is and spilled
// the rest to memory, thousands of times a pixel. The same work in passes that leave each other what they found in images
// needs a third of the registers, spills nothing but the ray query itself, and takes a twentieth of the time.
//
// So: one ray query a shader, called from one place; nothing kept across it that the next pass could work out or load; and
// what the driver made of a shader is read, not guessed (RADIANTE_PIPELINE_STATS, docs/dev/android.md).
#extension GL_EXT_nonuniform_qualifier : require
#extension GL_EXT_buffer_reference2 : require
#extension GL_EXT_buffer_reference_uvec2 : require
#extension GL_EXT_shader_explicit_arithmetic_types_int64 : require
#extension GL_EXT_control_flow_attributes : require
#extension GL_EXT_ray_query : require

#define PT_RAY_QUERY 1
#define RADIANTE_LINEAR_TEXTURES 1
#define USE_SHARC 0
#define SHARC_UPDATE 0
#define SHARC_QUERY 0

layout(set = 3, binding = 0, rgba16f) uniform image2D outputImage;
// The launch grid is the dispatch's: a pixel each.
#define gl_LaunchIDEXT gl_GlobalInvocationID
#define gl_LaunchSizeEXT uvec3(uvec2(imageSize(outputImage)), 1u)

#ifndef PHONE_GROUP_SIZE
#    define PHONE_GROUP_SIZE 8
#endif
layout(local_size_x = PHONE_GROUP_SIZE, local_size_y = PHONE_GROUP_SIZE, local_size_z = 1) in;

#include "world/phone/phone_common.glsl"
#include "world/phone/phone_state.glsl"
