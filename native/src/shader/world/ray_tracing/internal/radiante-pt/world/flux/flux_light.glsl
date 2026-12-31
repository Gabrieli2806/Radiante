#ifndef VPT_FLUX_LIGHT_GLSL
#define VPT_FLUX_LIGHT_GLSL

// The light on a surface: the sun or moon, one block light or held light, and what stands in for the light
// bounced further than the one ray traced for it.

// The sun, the moon, the End's flash or a lightning flash: where it is and the light it gives, nothing where there is
// none. The same for the whole picture: world/flux/frame.comp works it out, fluxLoadFrame takes it over.
vec3 g_sunDirection = vec3(0.0, 1.0, 0.0);
vec3 g_sunLight = vec3(0.0);
float g_sunSpread = 3000.0;
// The light of the open sky on a surface facing up, as the radiance a white one shows.
vec3 g_skyLight = vec3(0.0);
// The sun's light as the air shows it, partly in the sky's colour around it (applySampledLightChroma in
// pt/pt_volumetric.glsl): without that the night sky lacked nearly half of its blue.
vec3 g_airLight = vec3(0.0);

// What the light gathered by a ray that left for the sky is, along its way.
vec3 fluxSky(vec3 direction) {
    if (worldUBO.skyType == 2) { return dot(max(worldUBO.fogColor.rgb, vec3(0.0)), vec3(0.2126, 0.7152, 0.0722)) * vec3(0.6, 0.4, 0.9); }
    if (packSkyActive()) { return texture(skyFull, direction).rgb; }
    if (worldUBO.skyType != 1) { return vec3(0.0); }
    return mix(texture(skyFull, direction).rgb, celestialOvercastSky(direction, false), skyUBO.rainGradient);
}

void fluxLoadFrame() {
    vec4 sun = imageLoad(fluxFrameImage, ivec2(0, 0));
    g_sunDirection = sun.xyz;
    g_sunSpread = sun.w;
    g_sunLight = imageLoad(fluxFrameImage, ivec2(1, 0)).rgb;
    g_skyLight = imageLoad(fluxFrameImage, ivec2(2, 0)).rgb;
    g_airLight = imageLoad(fluxFrameImage, ivec2(3, 0)).rgb;
}

void fluxFindSun() {
    g_skyLight = 0.4 * fluxSky(vec3(0.0, 1.0, 0.0)) + 0.2 * fluxSky(vec3(0.8, 0.6, 0.0)) +
                 0.2 * fluxSky(vec3(-0.4, 0.6, 0.69282)) + 0.2 * fluxSky(vec3(-0.4, 0.6, -0.69282));
    bool flash = worldUBO.skyType == 2 && endFlashIntensity() > 1e-3;
    if (worldUBO.skyType != 1 && !flash && !(packSkyActive() && skyUBO.packSkyLight.a > 0.0)) { return; }
    bool lightning = lightningFlash() > 1e-3;
    g_sunDirection = lightning ? lightningDirection() : flash ? celestialSunDirection() : celestialLightDirection();
    g_sunSpread = lightning ? 400.0 : celestialSunDirection().y < 0.0 ? 1200.0 : 3000.0;
    shadowRay.radiance = vec3(0.0);
    shadowRay.throughput = vec3(1.0);
    shadowRay.insideBoat = 0u;
    shadowRay.pad0 = 0u;
    vptShadowMiss(shadowRay, vec3(0.0));
    g_sunLight = shadowRay.radiance * (lightning ? 1.0 : 1.0 - skyUBO.rainGradient);
    g_airLight = g_sunLight;
    vec3 around = max(texture(skyFull, g_sunDirection).rgb, vec3(0.0));
    float level = luminance709(around);
    if (!bedrockAtmosphereActive() && level > 1e-6) { g_airLight *= mix(vec3(1.0), around / level, 0.65); }
}

// A light a surface would get were nothing in between: the ray that finds out, and the light.
struct FluxRequest {
    vec3 origin;
    vec3 direction;
    float reach;
    vec3 light;
};

// The sun or the moon on a surface, and the ray that finds what stands in its light. As sampleSurfaceDirectLight has it
// (pt/pt_direct.glsl), with a pack's say in the light, its clouds' shadow and where the ray starts (flux_hooks.glsl).
bool fluxSun(FluxSurface s, vec3 view, vec2 xi, out FluxRequest request) {
    if (g_sunLight.r + g_sunLight.g + g_sunLight.b <= 0.0) { return false; }
    // Its own relief stands in the sun (carve.comp).
    if (g_fluxShaded) { return false; }
    float facing = dot(s.face, g_sunDirection);
    bool leaves = radianteIsLeaves(s.flags);
    bool frost = radianteIsFrost(s.flags);
    // Light comes through leaves and plants from behind, tinted by them, and round the edge of ice and snow.
    ptSetTranslucency(leaves ? PT_TRANSLUCENCY_LEAVES :
                      radianteIsPlant(s.flags) || (!frost && s.mat.subSurface > 0.0) ? PT_TRANSLUCENCY_FOLIAGE :
                      frost ? PT_TRANSLUCENCY_FROST : PT_TRANSLUCENCY_NONE,
                      s.mat.subSurface, leaves ? TRANSLUCENCY_LEAVES : frost ? TRANSLUCENCY_FROST :
                                        radianteIsPlant(s.flags) ? TRANSLUCENCY_PLANT : 0.0);
    vec3 response = vec3(0.0);
    if (facing > 0.0) {
        response = bedrockSolarBrdf(s.mat, view, s.normal, g_sunDirection);
        if (frost) {
            float wrap = (facing + FROST_WRAP) / (1.0 + FROST_WRAP);
            response += s.mat.albedo * FROST_TINT * (INV_PI * max(wrap * wrap - facing, 0.0) * g_translucency * max(VPT_TRANSLUCENCY, 0.0));
        }
    } else if (g_translucencyKind != PT_TRANSLUCENCY_NONE) {
        response = translucentBackLight(fluxSampled(s), view, g_sunDirection, facing);
    }
    request.direction = SampleVMFXi(xi, g_sunDirection, g_sunSpread);
    fluxSunHooks(s, view, request.direction, true, response);
    request.light = response * g_sunLight;
    if (max(request.light.r, max(request.light.g, request.light.b)) <= 1e-6) { return false; }
    request.origin = s.position + (facing >= 0.0 ? s.face : -s.face) * 0.0004;
    if (radianteIsPlant(s.flags)) {
        // A blade stands in the light of the sun behind it. Left to the ray, that came out in stripes with the sun along the
        // blade, where half of the rays met it: so it is worked out, from how much of the sun is on this side of it, and the
        // ray leaves the way it goes. The face kept is the blade's own, lifted half way up (flux_surface.glsl).
        vec2 blade = s.face.xz * inversesqrt(max(dot(s.face.xz, s.face.xz), 1e-6));
        float wide = 2.0 * inversesqrt(g_sunSpread);
        request.light *= dot(s.face.xz, s.face.xz) > 0.01 ? smoothstep(-wide, wide, dot(blade, g_sunDirection.xz)) : 1.0;
        if (max(request.light.r, max(request.light.g, request.light.b)) <= 1e-6) { return false; }
        request.origin = s.position + request.direction * 0.002;
    } else if (facing > 0.0) {
        // Nor does a wall the sun passes along stand in its own light.
        request.direction -= min(2.0 * dot(request.direction, s.face), 0.0) * s.face;
    }
    // Past the leaf block's own far faces, which are the leaves the light comes through.
    if (facing <= 0.0 && leaves) { request.origin += request.direction * LEAF_BLOCK_SKIP; }
    request.reach = 512.0;
    fluxMoveRay(true, g_sunDirection, request.origin, request.direction, request.reach);
#ifndef RADIANTE_HOOK_RAY_ORIGINS_DEFAULT
    // The way there is kept in a few bits, and a blade that is lit from both sides has nothing to be moved off along: every
    // other row of its texels stood in its own shade.
    if (radianteIsPlant(s.flags)) { request.origin += request.direction * 0.05; }
#endif
    return true;
}

// How rough a surface may be to have a ray for what it reflects. Ray Reconstruction cleans such a ray whatever it met. Without
// it a metal rougher than FLUX_SHEEN_FROM has its reflection gathered with the soft light, which is cleaned on its surface;
// a smoother one's would be smeared there as the camera moves, and is left as sharp as it is.
#if FLUX_RAW_LIGHT
const float FLUX_SHEEN_FROM = 2.0;
const float FLUX_SHINE_UNTIL = 1.0;
#else
const float FLUX_SHEEN_FROM = 0.3;
const float FLUX_SHINE_UNTIL = 0.35;
#endif
// Metal through and through: it has no colour of its own to light. What is metal in part, as most of Bedrock's gold is, is lit
// as anything else for the rest of it, and its reflection has a ray.
// Up to how rough a surface may be for its reflection to be something seen, with the stars and a lamp's picture in it, and not
// light gathered (VIEW_CHAIN_MAX_ROUGHNESS in pt/pt_bounce.glsl).
const float FLUX_SEEN_UNTIL = 0.3;
bool fluxMetal(FluxSurface s) { return s.mat.metallic > 0.9; }
bool fluxSheen(FluxSurface s) { return fluxMetal(s) && s.mat.roughness > FLUX_SHEEN_FROM; }

// Where a ray goes that a surface reflects, seen along `direction`: astray as the grain of its roughness has it, as the PC's
// (DisneySampleXi). A normal bent by hand came out too narrow, and rough gold showed what is in front of it like a mirror.
vec3 fluxReflected(FluxSurface s, vec3 direction, vec2 xi, out vec3 leaning) {
    vec3 along, across;
    Onb(s.normal, along, across);
    float alpha = vptReflectionAlpha(s.mat.roughness);
    vec3 view = ToLocal(along, across, s.normal, -direction);
    leaning = normalize(ToWorld(along, across, s.normal, SampleGGXVNDF(vec3(view.xy, max(view.z, 1e-3)), alpha, alpha, xi.x, xi.y)));
    vec3 way = reflect(direction, leaning);
    if (dot(way, s.face) <= 0.0) { way = reflect(direction, s.face); }
    return way;
}

// Rough enough for a lamp's shine on it to be worked out from the lamp rather than left to a ray to find: one in thousands did,
// and stood on the floor before the lamp as a dot, where there should be a glow.
bool fluxLampShines(float roughness) { return roughness > 0.35; }

// What a surface sends to the eye of a glowing face's light, as the PC's rays find it (DisneyEval): stone seen at a flat angle
// before a lamp shines as much as it is lit, twice what the sun's formula gives it.
vec3 fluxGlowBrdf(FluxSurface s, vec3 view, vec3 light) {
    float noV = max(dot(s.normal, view), 1e-3);
    float noL = max(dot(s.normal, light), 1e-3);
    vec3 middle = normalize(view + light);
    float noH = clamp(dot(s.normal, middle), 0.0, 1.0);
    float voH = clamp(dot(view, middle), 0.0, 1.0);
    float a2 = vptReflectionAlpha(s.mat.roughness);
    a2 *= a2;
    float spread = (a2 - 1.0) * noH * noH + 1.0;
    float maskV = 2.0 * noV / (noV + sqrt(a2 + (1.0 - a2) * noV * noV));
    float maskL = 2.0 * noL / (noL + sqrt(a2 + (1.0 - a2) * noL * noL));
    float sheen = a2 * INV_PI / (spread * spread) * vptReflectionMasking(maskV, maskL) / (4.0 * noV * noL);
    vec3 fresnel = (1.0 - s.mat.metallic) * vec3(DielectricFresnel(voH, 1.0 / 1.5)) +
                   s.mat.metallic * mix(s.mat.albedo, vec3(1.0), SchlickWeight(voH));
    return (s.mat.albedo * ((1.0 - s.mat.metallic) * max(1.0 - s.mat.emission, 0.0) * INV_PI) + fresnel * sheen) * noL;
}

// What is remembered of the block light picked, for the light grid (common/light_grid.glsl).
int g_gridCell = -1;
int g_gridSlot = -1;
uint g_gridIndex = 0u;
uint g_gridId = 0u;
float g_gridIncident = 0.0;
// Whether the light picked is what the player holds.
bool g_fluxHeld = false;

// One of what the player holds; as sampleOneHeldLight (common/block_light.glsl), without the ray. It is a ball and not a point,
// which `xi` picks a place on: from a point the shadows of grass and fences round the player had edges as if cut out.
bool fluxHeldLight(FluxSurface s, vec4 heldPos, vec4 heldColor, vec3 diffuse, vec2 xi, out FluxRequest request) {
    if (heldColor.w <= 0.0) { return false; }
    float height = 1.0 - 2.0 * xi.x;
    float angle = TWO_PI * xi.y;
    vec3 ball = vec3(sqrt(max(1.0 - height * height, 0.0)) * vec2(cos(angle), sin(angle)), height).xzy;
    vec3 toLight = heldPos.xyz + ball * VPT_HELD_LIGHT_RADIUS - s.position;
    float distance2 = max(dot(toLight, toLight), 0.04);
    float lightDistance = sqrt(distance2);
    vec3 direction = toLight / lightDistance;
    float cosine = dot(direction, s.normal);
    if (lightDistance >= heldPos.w || cosine <= 0.0 || dot(direction, s.face) <= 0.0) { return false; }
    float fade = 1.0 - pow(lightDistance / heldPos.w, 4.0);
    float falloff = heldColor.w > 1.5 ? 1.0 / max(distance2, 0.25) : vptFlameFalloff(distance2);
    request.light = heldColor.rgb * diffuse * (cosine * fade * fade * vptDayLift() * falloff *
                                               VPT_INDIRECT_LIGHT_STRENGTH * worldUBO.heldLightBrightness);
    request.origin = s.position + s.face * 0.0004;
    request.direction = direction;
    request.reach = max(lightDistance - 0.02, 0.0002);
    return request.light.r + request.light.g + request.light.b > 1e-7;
}

#ifndef FLUX_LIGHT_CANDIDATES
#    define FLUX_LIGHT_CANDIDATES 8
#endif

// How far a surface looks for lamps: as far as the PC's, the 27 sections around it, or only the eight nearest, where light is
// worked out for one pixel of four. A lamp further off is found by chance alone, by the ray that gathers light: seldom enough
// that its light ended in a straight line on the floor, and caves lit from afar were dark.
#if FLUX_FULL_LIGHT
#    define FLUX_GATHER_LAMPS vptGatherLightSlots
#    define FLUX_LAMP_REACHES vptInBlockLightReach
#else
#    define FLUX_GATHER_LAMPS vptGatherNearLightSlots
#    define FLUX_LAMP_REACHES vptInNearBlockLightReach
#endif

// One light for the surface's one ray, without the surface's own colour: a block light of the sections around, picked among a few by what each would
// give (sampleBlockLight in common/block_light.glsl), or what the player holds.
bool fluxBlockLight(FluxSurface s, vec3 view, inout uint seed, out FluxRequest request) {
    g_gridSlot = -1;
    // Of metal its shine under a torch or a lantern, whose lights no ray can meet; what glows its own rays find.
    bool metal = fluxMetal(s);
    float weight = (metal ? 1.0 : 1.0 - s.mat.metallic) * max(1.0 - s.mat.emission, 0.0);
    if (weight <= 1e-3) { return false; }
    vec3 diffuse = vec3(weight / PI);
    vec2 onBall = vec2(rand(seed), rand(seed));
    bool found = !metal && fluxHeldLight(s, vptHeldLightFrom(worldUBO.heldLightPos), worldUBO.heldLightColor, diffuse, onBall, request);
    FluxRequest other;
    if (!found && !metal) { found = fluxHeldLight(s, vptHeldLightFrom(worldUBO.offHandLightPos), worldUBO.offHandLightColor, diffuse, onBall, request); }
    g_fluxHeld = found;
    if (worldUBO.blockLightSampling == 0u) { return found; }

    int slots[28];
    int slotCount = FLUX_GATHER_LAMPS(s.position, slots);
    if (slotCount == 0) { return found; }
    VptLightGridCell cell = vptLoadLightGridCell(s.position, s.face);
    VPT_FILTER_LIGHT_GRID_CELL(cell, slots, slotCount)

    g_vptLitNormal = s.normal;
    float weightSum = 0.0;
    float chosenTarget = 0.0;
    vec3 chosenLight = vec3(0.0);
    vec3 chosenDirection = vec3(0.0);
    float chosenReach = 0.0;
    float chosenIncident = 0.0;
    bool chosenPoint = false;
    int chosenSlot = -1;
    uint chosenIndex = 0u;
    uint chosenId = 0u;
    [[dont_unroll]] for (int i = 0; i < FLUX_LIGHT_CANDIDATES; i++) {
        int slot;
        uint index;
        float chance;
        bool picked;
        VPT_PICK_ADAPTIVE_LIGHT(cell, slots, slotCount, seed, slot, index, chance, picked)
        if (!picked || chance <= 0.0) { continue; }
        VptPackedLight light = VptPackedLightBuffer(vptSlotLightAddress(slot)).lights[index];
        float area = light.p0Area.w;
        if (area <= 1e-8) { continue; }
        bool pointLight = vptIsPointLight(light);
        if (metal && !pointLight && !fluxLampShines(s.mat.roughness)) { continue; }
        vec2 xi = vec2(rand(seed), rand(seed));
        vec3 point = pointLight ? vptPointLightSample(light, xi, s.position) :
                                  vptSampleTrianglePoint(light.p0Area.xyz, light.p1.xyz, light.p2.xyz, xi) -
                                      vec3(worldUBO.cameraPos.xyz);
        vec3 toLight = point - s.position;
        float distance2 = dot(toLight, toLight);
        if (distance2 <= 1e-6) { continue; }
        float lightDistance = sqrt(distance2);
        vec3 direction = toLight / lightDistance;
        float cosine = dot(direction, s.normal);
        float leaving = pointLight ? 1.0 : dot(light.normal.xyz, -direction);
        if (cosine <= 0.0 || leaving <= 0.0 || dot(direction, s.face) <= 0.0) { continue; }
        float falloff = pointLight ? vptPointLightFalloff(light, s.position) :
                                     leaving / distance2 * vptLightRangeFade(lightDistance);
        vec3 thrown = vptCastLight(light.radiance, area);
        vec3 arriving = thrown * (cosine * falloff);
        vec3 returned = arriving * diffuse;
        float target = dot(returned, vec3(0.2126, 0.7152, 0.0722));
        if (target <= 1e-10) { continue; }
        float share = target * area / chance;
        weightSum += share;
        if (rand(seed) * weightSum < share) {
            chosenTarget = target;
            chosenLight = returned;
            chosenDirection = direction;
            // Short of the light, so that its own block does not shade it (common/block_light.glsl).
            chosenReach = max(lightDistance - 0.02 - (pointLight ? 0.7 * light.normal.x : 0.0), 0.0002);
            chosenPoint = pointLight;
            chosenSlot = slot;
            chosenIndex = index;
            chosenId = floatBitsToUint(light.sourceIDData.x);
            chosenIncident = dot(arriving, vec3(0.2126, 0.7152, 0.0722)) * area;
        }
    }
    if (chosenTarget <= 0.0) { return found; }
    vec3 light = chosenLight / chosenTarget * (weightSum / float(FLUX_LIGHT_CANDIDATES)) *
                 (VPT_INDIRECT_LIGHT_STRENGTH * worldUBO.emissionBrightness);
    if (chosenPoint || fluxLampShines(s.mat.roughness)) {
        // A surface shines under a lamp, too (vptPointLightBrdf in common/block_light.glsl); here in its own colour, which is
        // laid on only when the light is smoothed. Without it the ground round a torch had a fifth less light than it should.
        LabPBRMat wide = s.mat;
        float rough = clamp(wide.roughness, 0.0, 1.0);
        wide.roughness = max(rough + (1.0 - rough) * 0.5 * sqrt(1.5 * rough), 0.01);
        wide.albedo = max(wide.albedo, vec3(0.02));
        float straight = INV_PI * max(dot(s.normal, chosenDirection), 1e-3);
        vec3 back = chosenPoint ? bedrockSolarBrdf(wide, view, s.normal, chosenDirection) : fluxGlowBrdf(s, view, chosenDirection);
        light *= metal ? min(back / straight, vec3(64.0)) :
                         vec3(clamp(luminance709(back) / (luminance709(wide.albedo) * weight * straight), 0.0, 16.0));
    }
    if (found) {
        // One ray for the two, drawn by how much each has to give and carrying the light of both.
        float held = max(request.light.r, max(request.light.g, request.light.b));
        float block = max(light.r, max(light.g, light.b));
        if (rand(seed) * (held + block) < held) {
            request.light *= (held + block) / held;
            return true;
        }
        light *= (held + block) / max(block, 1e-9);
    }
    g_fluxHeld = false;
    request.light = light;
    request.origin = s.position + s.face * 0.0004;
    request.direction = chosenDirection;
    request.reach = chosenReach;
    if (cell.cellIndex >= 0 && vptShouldRecordLightGrid(gl_LaunchIDEXT.xy)) {
        g_gridCell = cell.cellIndex;
        g_gridSlot = chosenSlot;
        g_gridIndex = chosenIndex;
        g_gridId = chosenId;
        g_gridIncident = chosenIncident;
    }
    return true;
}

// The light round a surface no ray was traced for, from the light Minecraft works out for every block: its sky light
// tells how much of the sky's light gets there, its block light how near a lamp is.
#ifndef FLUX_LAMP_LIGHT
#    define FLUX_LAMP_LIGHT vec3(0.30, 0.17, 0.08)
#endif
vec3 fluxLampLight(FluxSurface s) {
    return FLUX_LAMP_LIGHT * (s.light.x * s.light.x * s.light.x * worldUBO.emissionBrightness * vptDayLift());
}
// How much of the light on the ground it sends back, taken for all ground alike.
const float FLUX_GROUND = 0.35;
// Under water it is the glow of the water, from all around (gather.comp); negative elsewhere.
vec3 g_waterAround = vec3(-1.0);

vec3 fluxAmbient(FluxSurface s) {
    if (g_waterAround.b >= 0.0) { return g_waterAround; }
    float open = s.light.y * s.light.y;
    float up = 0.5 + 0.5 * s.normal.y;
    // A wall sees half the sky, and half the ground in the sun: by day the brighter half.
    vec3 ground = FLUX_GROUND * (g_skyLight + g_sunLight * (INV_PI * max(g_sunDirection.y, 0.0)));
    return (g_skyLight * up + ground * (1.0 - up)) * open + fluxLampLight(s);
}

// The sun on a surface no shadow ray was traced for: where Minecraft's sky light is at its fullest there is nothing over it.
vec3 fluxSunGuess(FluxSurface s) {
    return g_sunLight * (INV_PI * max(dot(s.face, g_sunDirection), 0.0) * smoothstep(0.86, 1.0, s.light.y));
}

// A direction out of a surface, as often as light arriving that way counts.
vec3 fluxScatter(FluxSurface s, vec2 xi) {
    float z = 1.0 - 2.0 * xi.x;
    float angle = TWO_PI * xi.y;
    vec3 direction = s.normal * 1.0001 + vec3(sqrt(max(1.0 - z * z, 0.0)) * vec2(cos(angle), sin(angle)), z);
    direction *= inversesqrt(max(dot(direction, direction), 1e-12));
    float out_ = dot(direction, s.face);
    return out_ > 0.0 ? direction : direction - s.face * (2.0 * out_ - 1e-3);
}

// What a surface glows with: as the camera sees it, or as light on something else (pt/pt_shade_default.glsl).
vec3 fluxGlow(FluxSurface s, bool seen) {
    bool lava = radianteIsLava(s.flags);
    float emission = s.mat.emission;
    vec3 colour;
    if (seen) {
        colour = lava ? vptLavaGlowColour(s.tint) : vptSeenGlowColour(s.tint);
        if (!lava && emission > 0.0) {
            float shown = vptSeenGlow(emission, s.tint);
            if (s.mode == ALPHA_MODE_CUTOUT && emission >= VPT_FLAME_MIN_EMISSION) {
                shown = max(shown, vptSeenGlowFloor(emission * VPT_FLAME_GLOW_BOOST));
            }
            emission = shown;
        }
    } else {
        colour = lava ? vptLavaGlowColour(s.tint) : vptEmissiveColour(s.tint);
        emission *= vptDayLift();
    }
    float strength = max(s.emissionTint.r, max(s.emissionTint.g, s.emissionTint.b));
    vec3 tint = s.emissionTint;
    if (seen) {
        tint = strength > 0.0 && abs(strength - 1.0) > 0.01 ? vec3(clamp(sqrt(strength), 0.4, 1.8)) : vec3(1.0);
    }
    float vertexGlow = s.vertexGlow;
    if (vertexGlow < 0.0) {
        vertexGlow = !seen ? 0.0 : vptIsModelGlow(vertexGlow) ? vptModelGlow(vertexGlow) : -vertexGlow;
    }
    return (colour * (emission * VPT_BEDROCK_SEEN_EMISSION * worldUBO.emissionBrightness) + s.tint * vertexGlow) * tint;
}

#endif // VPT_FLUX_LIGHT_GLSL
