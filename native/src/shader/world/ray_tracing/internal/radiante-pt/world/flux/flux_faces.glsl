#ifndef VPT_FLUX_FACES_GLSL
#define VPT_FLUX_FACES_GLSL

// The light on the faces of the world, kept where they are: the faces round the camera in two grids that go round as it moves,
// one a block wide and one of four by four by four blocks. The world is made of blocks, so where a face is, and which way it
// looks, is all the address it needs.
//
// A ray that gathers light, or shows a reflection, ends on a face and takes from here what light that gets. It asks for the
// face by that, and tells where it met it. Each frame some of the faces asked for get rays of their own (face_sun.comp and
// those after it): one to the sun, one to a lamp, and one to the open that takes from here in its turn. None of it goes by
// the picture, so what a room looks like does not depend on where the camera has been; and as no surface sends back all it
// gets, the light settles on one answer whatever it started from. Minecraft's own light only stands in for a face that was
// never asked for.
//
// Needs flux_light.glsl and flux_change.glsl.

struct FluxFace {
    vec4 light; // from lamps, the sky and other faces, as the radiance a white face shows; a: over how many looks
    uint point; // where on it the last ray met it, 8 bits an axis, and when it was given light last, in eights of frames
    uint asked; // the frame it was asked for in
    uint sun;   // the share of the sun that gets there (fluxPackShare)
    uint key;   // which cell of the world this is now
};

struct FluxWork {
    uvec4 face;    // x: which one, FLUX_NO_FACE for none
    vec4 position; // a: 1 where the sun can be seen from
    vec4 normal;
    vec4 light;
    uvec4 record;
};

layout(std430, set = 5, binding = RADIANTE_BUFFER_FLUX_FACES) buffer FluxFaces { FluxFace faces[]; }
fluxFaces;
layout(std430, set = 5, binding = RADIANTE_BUFFER_FLUX_ASKS) buffer FluxAsks {
    uint count[2];
    uint epoch; // goes up when all that is kept is of another time or place: the hour set, another dimension
    uint skyType;
    uint list[];
}
fluxAsks;
layout(std430, set = 5, binding = RADIANTE_BUFFER_FLUX_WORK) buffer FluxWorks { FluxWork work[]; }
fluxWork;

const uint FLUX_NO_FACE = 0xFFFFFFFFu;
const uint FLUX_LIST = 262144u;
const ivec3 FLUX_CELLS = ivec3(64, 32, 64);
const uint FLUX_LEVEL_FACES = 64u * 32u * 64u * 6u;
// A face learns fast for so many looks, then holds still: as faces are lit by one another, a mean over all it ever saw closes in on
// the answer ever more slowly, and a white room took ten seconds to lose the light it had been guessed to have.
const float FLUX_LEARNS = 160.0;
const float FLUX_LOOKS = 192.0;
float fluxShare(float looks) { return looks > FLUX_LEARNS ? 1.0 / 96.0 : max(2.0 / (looks + 1.0), 1.0 / 16.0); }

vec3 fluxCamera() { return vec3(worldUBO.cameraPos.xyz); }

vec3 fluxAxis(int way) {
    vec3 axis = vec3(0.0);
    axis[way >> 1] = (way & 1) != 0 ? 1.0 : -1.0;
    return axis;
}

// The cell a face at `position` belongs to, that is the block of air before it, and which of the six ways it looks.
ivec3 fluxCell(vec3 position, vec3 normal, int level) { return ivec3(floor(position + fluxCamera() + normal * 0.3)) >> (2 * level); }
int fluxWay(vec3 normal) {
    vec3 along = abs(normal);
    return along.x >= along.y && along.x >= along.z ? (normal.x > 0.0 ? 1 : 0) :
           along.y >= along.z                       ? (normal.y > 0.0 ? 3 : 2) :
                                                      (normal.z > 0.0 ? 5 : 4);
}
bool fluxReaches(ivec3 cell, int level) {
    ivec3 off = cell - (ivec3(floor(fluxCamera())) >> (2 * level));
    return all(greaterThanEqual(off, -FLUX_CELLS / 2 + 1)) && all(lessThan(off, FLUX_CELLS / 2 - 1));
}
uint fluxIndex(ivec3 cell, int way, int level) {
    uvec3 at = uvec3(cell & (FLUX_CELLS - 1));
    return uint(level) * FLUX_LEVEL_FACES + at.x + 64u * (at.y + 32u * (at.z + 64u * uint(way)));
}
uint fluxKey(ivec3 cell) { return xxhash32(uvec3(cell) ^ uvec3(0u, fluxAsks.epoch << 16u, 0u)) | 1u; }
// About how many frames ago a face was given light last.
uint fluxStamp() { return (worldUBO.frameCounter >> 3u) & 255u; }
float fluxAge(uint point) { return 8.0 * float((fluxStamp() - (point >> 24u)) & 255u); }

// Where on a face a ray met it, in 256 steps an axis. What blocks are made of lies on sixteenths, which are edges between
// steps: a point along the face is kept as the middle of its step, so on the side of a wall or a stair it was on. Rounded to
// the nearest step it could come to lie inside the block beside it, from where a ray sees the daylight on the block's far
// side: corners glowed, and all that is lit from them. Across the face it is the plane itself, or a little before it; the
// last step is the far end of the cell.
uint fluxPackPoint(vec3 along, vec3 axis) {
    uvec3 steps = uvec3(min(along * 256.0 + 0.5 * abs(axis) + 0.48 * axis, 255.0));
    return steps.x | (steps.y << 8u) | (steps.z << 16u);
}
vec3 fluxUnpackPoint(uint point, int way) {
    vec3 steps = vec3(point & 255u, (point >> 8u) & 255u, (point >> 16u) & 255u);
    vec3 along = (steps + 0.5) / 256.0;
    float plane = steps[way >> 1];
    along[way >> 1] = plane > 254.5 ? 1.0 : plane / 256.0;
    return along;
}

// Asks for light on a face this frame's rays met, one that looks along `axis`: for the list of `turn`.
void fluxAsk(uint index, uint key, vec3 position, vec3 axis, ivec3 cell, int level, uint turn) {
    if (fluxFaces.faces[index].asked == worldUBO.frameCounter) { return; }
    if (atomicExchange(fluxFaces.faces[index].asked, worldUBO.frameCounter) == worldUBO.frameCounter) { return; }
    vec3 along = (position + fluxCamera()) * exp2(float(-2 * level)) - vec3(cell);
    // Not from the very edge of a cell. Where a floor meets a wall the last of the floor may count as the cell beside it, which
    // is inside the wall: from in there nothing hides the lava buried behind, and that face, lit by it, lent its light to the
    // half block around (fluxLight). Every edge of a dark room over lava glowed (#98).
    vec3 inside = min(along, 1.0 - along) + abs(axis);
    if (min(inside.x, min(inside.y, inside.z)) < 0.002) { return; }
    float looks = fluxFaces.faces[index].light.a;
    if (fluxFaces.faces[index].key != key) {
        fluxFaces.faces[index].key = key;
        fluxFaces.faces[index].light = vec4(0.0);
        fluxFaces.faces[index].sun = 0u;
        looks = 0.0;
    } else if (looks >= FLUX_LEARNS && ((index * 7u + worldUBO.frameCounter) & 3u) != 0u) {
        return; // well known: once in a while
    }
    along = clamp(along, vec3(0.0), vec3(1.0));
    fluxFaces.faces[index].point = (fluxFaces.faces[index].point & 0xFF000000u) | fluxPackPoint(along, axis);
    uint place = atomicAdd(fluxAsks.count[turn], 1u);
    if (place < FLUX_LIST) { fluxAsks.list[turn * FLUX_LIST + place] = index; }
}

// What stands in for the light on a face nothing is known of. By Minecraft's sky light alone a room with a window is nearly
// as bright as the open.
vec3 fluxGuess(FluxSurface s) {
    vec3 lamp = fluxLampLight(s);
    return (fluxAmbient(s) - lamp) * mix(0.25, 1.0, smoothstep(0.86, 1.0, s.light.y)) + lamp;
}

struct FluxLight {
    vec3 soft;   // but for the sun's
    vec3 sun;    // the share of the sun's that gets there
    float looks; // how well it is known
};

FluxLight fluxLoad(uint index, uint key) {
    if (fluxFaces.faces[index].key != key) { return FluxLight(vec3(0.0), vec3(0.0), 0.0); }
    vec4 light = fluxFaces.faces[index].light;
    return finiteVec3(light.rgb) ? FluxLight(light.rgb, fluxUnpackShare(fluxFaces.faces[index].sun), light.a) :
                                   FluxLight(vec3(0.0), vec3(0.0), 0.0);
}

// The light on a surface out of the picture. `turn`: the list to ask on. `xi`: 0 to 1, with which the edges between blocks are
// blurred: a block has one light, and read as it stands its neighbours showed as squares.
FluxLight fluxLight(FluxSurface s, vec2 xi, uint turn) {
    int way = fluxWay(s.face);
    vec3 axis = fluxAxis(way);
    FluxLight best = FluxLight(vec3(0.0), vec3(0.0), 0.0);
    [[dont_unroll]] for (int level = 0; level < 2; level++) {
        ivec3 cell = fluxCell(s.position, s.face, level);
        if (!fluxReaches(cell, level)) { continue; }
        uint key = fluxKey(cell);
        uint index = fluxIndex(cell, way, level);
        // Not of the back of a solid block's face, which a ray meets that slipped in at an edge: the cell before it is inside the
        // block, where nothing hides the lamp walled in beside it, and that light was lent to the face next to it outside (#105).
        if (!s.behind || s.mode != ALPHA_MODE_OPAQUE) { fluxAsk(index, key, s.position, axis, cell, level, turn); }
        FluxLight here = fluxLoad(index, key);
        // One beside it, as often as it is near, where there is a face that is as well known.
        vec3 aside = (axis.x != 0.0 ? vec3(0.0, xi - 0.5) : axis.y != 0.0 ? vec3(xi.x - 0.5, 0.0, xi.y - 0.5) : vec3(xi - 0.5, 0.0)) *
                     exp2(float(2 * level));
        ivec3 beside = fluxCell(s.position + aside, s.face, level);
        if (beside != cell && here.looks >= 4.0) {
            uint aside_ = fluxIndex(beside, way, level);
            FluxLight other = fluxLoad(aside_, fluxKey(beside));
            // Not one no ray has met for a while: past the edge of a wall there is none, but some kept what they once got.
            if (other.looks >= 4.0 && fluxAge(fluxFaces.faces[aside_].point) < 120.0) { here = other; }
        }
        float share = best.looks <= 0.0 ? 1.0 : clamp(1.0 - best.looks / 8.0, 0.0, 1.0);
        if (here.looks > 0.0) {
            best.soft = mix(best.soft, here.soft, share);
            best.sun = mix(best.sun, here.sun, share);
            best.looks = max(best.looks, here.looks);
        }
        if (best.looks >= 8.0) { break; }
    }
    if (best.looks < 4.0) {
        float known = best.looks / 4.0;
        best.soft = mix(fluxGuess(s), best.soft, known);
        best.sun = mix(vec3(smoothstep(0.86, 1.0, s.light.y)), best.sun, known);
    }
    return best;
}

// The light on a flat surface the camera sees itself, as the top or a side of water: blended evenly between the middles of the
// four blocks around, for one light a block shows as squares there, with an edge at every block where a shadow lies across.
// `own`: its light as fluxLight has it.
FluxLight fluxLightLevel(FluxSurface s, FluxLight own) {
    // The axis it looks along, 1 there: up or down for the top, however it slopes, and one of the other two for a side.
    float level = step(0.5, abs(s.face.y));
    vec3 across = vec3((1.0 - level) * step(0.5, abs(s.face.x)), level, 0.0);
    across.z = 1.0 - across.x - level;
    int way = int(2.0 * level + 4.0 * across.z + step(0.0, dot(across, s.face))); // fluxWay
    // Along the surface half a block back, to the middles; across it the block of air before it, as fluxCell has it.
    vec3 place = s.position + fluxCamera() + mix(vec3(-0.5), s.face * 0.3, across);
    ivec3 corner = ivec3(floor(place));
    vec3 part = fract(place) * (1.0 - across);
    // Of the number of a block the first bit is a step one way along the surface, the second the other way; none across it.
    ivec3 shift = ivec3(0, across.z, 1.0 - across.z);
    ivec3 along = ivec3(1.0 - across);
    vec3 soft = vec3(0.0);
    vec3 sun = vec3(0.0);
    [[dont_unroll]] for (int i = 0; i < 4; i++) {
        ivec3 step_ = (ivec3(i) >> shift) & along;
        ivec3 beside = corner + step_;
        vec3 near = mix(1.0 - part, part, vec3(step_));
        // One out of the grid's reach has another's key.
        FluxLight here = fluxLoad(fluxIndex(beside, way, 0), fluxKey(beside));
        if (here.looks < 4.0) { here = own; }
        float share = near.x * near.y * near.z;
        soft += share * here.soft;
        sun += share * here.sun;
    }
    return FluxLight(soft, sun, own.looks);
}

// What stone and wood throw back of the light all round them besides their own colour, by reflection. Little, but light in a room
// goes from wall to wall many times: without it whatever only such light reaches was a tenth too dark.
#ifndef FLUX_SHEEN
#    define FLUX_SHEEN 0.03
#endif

// The light a surface sends back to a ray that met it, going `way`.
vec3 fluxSentBack(FluxSurface s, vec3 way, vec2 xi, uint turn) {
    // Under water it is the glow of the water, from all around.
    if (g_waterAround.b >= 0.0) { return s.mat.albedo * (fluxAmbient(s) + fluxSunGuess(s)); }
    FluxLight light = fluxLight(s, xi, turn);
    // Metal scatters none of the sun, it throws it on in one direction: taken for paint, a floor of gold made the wall beside it
    // yellow.
    return (s.mat.albedo + FLUX_SHEEN * (1.0 - s.mat.metallic)) * light.soft + (1.0 - s.mat.metallic) * fluxSunSentBack(s, -way, g_sunDirection, g_sunLight) * light.sun;
}

// The lists by turns: this frame's rays ask on one, which its updates take up; the rays of those ask on the other.
uint fluxTurn() { return worldUBO.frameCounter & 1u; }

// Where a face is and how it stands, from its number.
bool fluxPlace(uint index, uint key, uint point, out vec3 position, out vec3 normal) {
    int level = int(index / FLUX_LEVEL_FACES);
    uint rest = index % FLUX_LEVEL_FACES;
    ivec3 at = ivec3(rest & 63u, (rest >> 6u) & 31u, (rest >> 11u) & 63u);
    int way = int(rest >> 17u);
    vec3 camera = fluxCamera();
    ivec3 middle = ivec3(floor(camera)) >> (2 * level);
    ivec3 cell = middle + ((at - middle + FLUX_CELLS / 2) & (FLUX_CELLS - 1)) - FLUX_CELLS / 2;
    normal = fluxAxis(way);
    position = vec3((cell << (2 * level)) - ivec3(floor(camera))) - fract(camera) + fluxUnpackPoint(point, way) * exp2(float(2 * level));
    return key == fluxKey(cell);
}

// A face as the functions that light a surface take it: white and dull.
FluxSurface fluxSurface(vec3 position, vec3 normal) {
    FluxSurface s;
    s.position = position;
    s.face = s.normal = normal;
    s.mat.albedo = vec3(1.0);
    s.mat.f0 = vec3(0.0);
    s.mat.roughness = 1.0;
    s.mat.metallic = 0.0;
    s.mat.emission = 0.0;
    s.tint = s.stored = s.colour = vec3(1.0);
    s.alpha = 1.0;
    s.behind = false;
    s.emissionTint = vec3(0.0);
    s.vertexGlow = 0.0;
    s.light = vec2(0.0);
    s.flags = 0u;
    s.mode = ALPHA_MODE_OPAQUE;
    s.group = FLUX_GROUP_DEFAULT;
    return s;
}

// A point of the unit square for one use at a face, which goes evenly over it from one look to the next. By chance alone the
// mean of the looks wandered, a whole block face at a time, and a room lit by a few of them breathed with the camera still.
vec2 fluxEven(uint index, uint use) {
    float looks = fluxFaces.faces[index].light.a;
    // Well known, a face is looked at every fourth frame (fluxAsk).
    uint count = looks < FLUX_LEARNS ? uint(max(looks, 0.0)) : worldUBO.frameCounter >> 2u;
    uint hash = xxhash32(uvec3(index, use, 0x55u));
    return fract(vec2(hash & 0xFFFFu, hash >> 16u) / 65536.0 + float(count & 4095u) * vec2(0.7548776662, 0.5698402910));
}

// Which piece of work an invocation of face_*.comp has.
uint fluxWorkOf(uvec3 id, uvec3 groups) { return id.y * groups.x * 8u + id.x; }

#endif // VPT_FLUX_FACES_GLSL
