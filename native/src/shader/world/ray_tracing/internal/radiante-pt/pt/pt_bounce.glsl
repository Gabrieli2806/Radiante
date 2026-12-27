#ifndef VPT_PT_BOUNCE_GLSL
#define VPT_PT_BOUNCE_GLSL

// The bounces after the first hit: the split into reflection and refraction at transparent surfaces, the bounce loop
// with the SHaRC query and Russian roulette (traceSecondary), and the averaged variant for the hand. Moved verbatim
// out of world.rgen.

bool initTransparent(MainRay rayState,
                     MaterialInfo mat,
                     vec3 incomingDirection,
                     vec3 normal,
                     vec3 worldPos,
                     uint branchSalt,
                     bool isReflection,
                     out MainRay branchRay) {
    vec3 incident = normalize(incomingDirection);
    vec3 viewDir = -incident;
    float eta = dot(viewDir, normal) > 0.0 ? (1.0 / mat.ior) : mat.ior;
    vec2 branchAux = rayLoadAux(rayState);
    bool isWaterSurface = branchAux.y > 0.5;
    // Bedrock compatibility: a glass block is seen straight through, undistorted, with a Fresnel reflection of the
    // world on its face (as Bedrock RTX shows it); the view behind goes on as a camera view, through the far face
    // as through a pane (default.rchit). Water keeps its refraction.
    bool bedrockGlass = VPT_FRESNEL_MODEL != 0 && !isWaterSurface;
    if (bedrockGlass) { eta = 1.0 / mat.ior; }
    if (isWaterSurface) {
        eta = branchAux.y > 1.5 ? mat.ior : 1.0 / mat.ior;
        if (dot(incident, normal) > 0.0) { normal = -normal; }
    }
    float fresnel = clamp(vptInterfaceFresnel(abs(dot(viewDir, normal)), eta), 0.0, 1.0);
    // Water seen from inside it, and the sides of water, are looked straight through (see the water branch of
    // pt_shade_default.glsl, which does the same for every later surface of the path): no circle of sky overhead
    // with a mirror around it for a camera under water, and no wall sliding about behind a waterfall.
    bool waterStraight = isWaterSurface && (branchAux.y > 1.5 || abs(normal.y) < 0.5);
    if (waterStraight && branchAux.y > 1.5) {
        // From inside, the little a surface would mirror is not worth a path of its own: one ray, the view.
        if (isReflection) { return false; }
        fresnel = 0.0;
    }

    vec3 branchDirection = isReflection ? reflect(incident, normal) :
                           (bedrockGlass || waterStraight ? incident : refract(incident, normal, eta));
    if (dot(branchDirection, branchDirection) <= 1e-6) { return false; }
    branchDirection = normalize(branchDirection);

    // Water is coloured by its medium on the way through (see default.rchit), so its surface lets light through
    // untinted; glass takes its colour here.
    vec3 refractionTint = isWaterSurface && waterMediumActive() ?
                              vec3(1.0) :
                              clamp(viewGlassTint(mat.albedoValue.rgb, mat.albedoValue.a), vec3(0.0), vec3(1.0));
    vec3 branchThroughput = isReflection ? vec3(fresnel) : refractionTint * (1.0 - fresnel);
    if (max(branchThroughput.r, max(branchThroughput.g, branchThroughput.b)) <= 1e-6) { return false; }
    float originBias = isWaterSurface ? max(branchAux.x, 0.0002) : 0.0001;

    branchRay = rayState;
    branchRay.origin = worldPos + (dot(branchDirection, normal) > 0.0 ? normal : -normal) * originBias;
    branchRay.direction = branchDirection;
    branchRay.radiance = vec3(0.0);
    // Seen through stained glass the water is coloured by it like everything else behind the pane. Starting the two
    // branches afresh left ponds and the sea at full brightness in a view the glass had darkened.
    branchRay.throughput = branchThroughput * clamp(g_passThroughTint, vec3(0.0), vec3(1.0));
    branchRay.hitT = 0.0;
    branchRay.seed = xxhash32(uvec3(rayState.seed, branchSalt, worldUBO.seed));
    raySetStop(branchRay, false);
    raySetContinue(branchRay, false);
    raySetNoisy(branchRay, false);
    branchRay.prevScenePos = vec3(0.0);
    branchRay.hasPrevScenePos = 0u;
    branchRay.normal = vec3(0.0);
    raySetLobeType(branchRay, isReflection ? 1u : 2u);
    if (bedrockGlass && !isReflection) { raySetCameraPath(branchRay, true); }
    raySetIgnoreWaterSelf(branchRay, isWaterSurface);
    // The same rule as a water hit's own bounce (see default.rchit): off the top by direction, through a side by swap.
    if (isWaterSurface) {
        bool incomingWater = branchAux.y > 1.5;
        raySetInWater(branchRay, isReflection ? incomingWater : !incomingWater);
    }
    raySetIndirectVolumetricCloud(
        branchRay, vptShouldCaptureIndirectVolumetricCloud(isReflection ? 1u : 2u, mat.roughness));
    branchRay.directLightRadiance = vec3(0.0);
    return true;
}

#ifndef VPT_MIRROR_EXTRA_BOUNCES
#    define VPT_MIRROR_EXTRA_BOUNCES 8
#endif
// A macro rather than a const: the setting changes live, read from the world uniform, and a global const needs a
// value known when the shader is compiled.
#define MIRROR_EXTRA_BOUNCES VPT_MIRROR_EXTRA_BOUNCES
// Crossings of water or clear glass a light-gathering path makes for free (traceSecondary): one in and one out, which
// is what the floor of a pool needs to see the sky.
const int GATHER_FREE_CROSSINGS = 2;
// Clouds' faces, beams and see-through particles a view past its first surface may meet, as many as the camera's own
// (preparePrimary): into a cloud and out of it.
const int VIEW_LAYERS = 2;
// How rough a surface may be for its reflection to count as what the camera sees (traceSecondary's viewChain).
const float VIEW_CHAIN_MAX_ROUGHNESS = 0.3;
// How much of the pixel a view past its first surface must still carry to go on as one (traceSecondary's viewChain).
const float VIEW_CHAIN_MIN_THROUGHPUT = 0.1;

#ifndef VPT_EXPOSURE_DAY_MAX
#    define VPT_EXPOSURE_DAY_MAX 2.5
#endif
#ifndef VPT_TRANSPARENT_CHECKERBOARD
#    define VPT_TRANSPARENT_CHECKERBOARD 0
#endif

// One of the two cells of a checkerboard that swaps every frame: half the pixels do a piece of work this frame, the
// other half the next, as Bedrock RTX splits its frame. The denoiser fills in the half left out.
bool checkerboardCell(ivec2 pixel) {
    return ((pixel.x + pixel.y + int(worldUBO.frameCounter & 1u)) & 1) == 0;
}

#if VPT_NRD_SIGNALS
// Metal smoother than this is a mirror to NRD (main_paths.glsl).
const float NRD_MIRROR_ROUGHNESS = 0.02;
#endif

// The path being traced is one of the two a water or glass surface splits into (traceTransparent): see where
// traceSecondary reads it.
bool g_transparentBranch = false;

#if VPT_NRD_SIGNALS
// What one of those two views shows, for NRD, which cleans each by the surface seen in it and not by the water's own
// (main_guides.glsl): the first surface that is no window, its colour and side, how far along the view it is, how far
// its own light came, and the light met on the way to it, which is not its own.
const int SEEN_NOTHING = 0;
const int SEEN_SURFACE = 1;
const int SEEN_SKY = 2;
struct SeenSurface {
    int kind;
    vec3 albedo;
    vec3 normal;
    float distance;
    float bounce;
    vec3 before;
};
const SeenSurface SEEN_NONE = SeenSurface(SEEN_NOTHING, vec3(0.0), vec3(0.0, 1.0, 0.0), 0.0, 0.0, vec3(0.0));
SeenSurface g_seen = SEEN_NONE;
// The path being traced is a reflection on glass in front of the surface in view (main_primary.glsl).
bool g_noteReflection = false;

void noteSeen(MainRay ray) {
    bool sky = ray.hitT == INF_DISTANCE;
    if (g_seen.kind == SEEN_NOTHING) {
        if (sky) {
            g_seen.kind = SEEN_SKY;
            return;
        }
        g_seen.distance += ray.hitT;
        // Nor is a cloud or a beam the surface seen: their light has no noise.
        if (rayIsPassThrough(ray) || rayShouldContinue(ray)) { return; }
        vec4 albedo = rayLoadMaterial(ray).albedoValue;
        g_seen.kind = SEEN_SURFACE;
        g_seen.albedo = albedo.rgb * albedo.a;
        g_seen.before = min(max(ray.prevScenePos, vec3(0.0)), ray.radiance);
        g_seen.normal = dot(ray.normal, ray.normal) > 0.25 ? normalize(ray.normal) : vec3(0.0, 1.0, 0.0);
    } else if (g_seen.kind == SEEN_SURFACE && g_seen.bounce == 0.0) {
        g_seen.bounce = sky ? 1000.0 : ray.hitT;
    }
}
#endif

void traceSecondary(inout MainRay rayState,
                   int startBounce,
                   int isHand,
#if SHARC_QUERY && USE_SHARC
                   SharcParameters sharcParameters,
                   inout int sharcDebugBounceCount,
                   inout bool sharcCacheHit,
#endif
                   out bool hasSecondHit,
                   out float secondHitDistance) {
    bool isPrimaryCameraPath = true;
    hasSecondHit = false;
    secondHitDistance = 0.0;

    // Bounces off a mirror or through clear glass do not count against the budget, up to MIRROR_EXTRA_BOUNCES more:
    // two mirrors facing each other used up the few bounces in the first reflections, and the mirror seen inside the
    // mirror came out black.
    int extraBounces = 0;
    // The same for light gathered through water or glass, but only this many times a path: see below.
    int gatherCrossings = 0;
    // The view through glass or water still going straight on, and the weather it has met (see weatherSeen).
    bool weatherView = false;
    int weatherStreaks = 0;
    bool viewChain = false;
    // The view chain has been off a mirror-like surface at least once, not only through see-through ones.
    bool viewReflected = false;
    // The view chain has just gone through a vanilla cloud, a beam or a particle, which bend and scatter nothing: it is
    // still that view. Ended there, a cloud in a reflection had black behind it for the sky. Each is a step on top of the
    // budget: paid out of the mirrors', the clouds behind two sheets of falling water were dark for want of the sky.
    bool throughLayer = false;
    int layersMet = 0;
    // Counted from the surface the camera first stops at: each glass face the view crossed on its way there is one
    // step of startBounce, and a wall seen through two blocks of glass had used up the whole budget before its first
    // bounce and came out black.
    int budget = VPT_NUM_RAY_BOUNCES + max(startBounce - 1, 0);
    for (int b = startBounce; b < budget + extraBounces + min(layersMet, VIEW_LAYERS + 1); b++) {
        if (rayShouldStop(rayState)) break;

        uint mask;
        float len;
        uint leavingLobeType = rayLobeType(rayState);
        uint firstBounceLobeType = b == startBounce ? leavingLobeType : 0u;
        // Still what the camera sees, off or through one mirror-like surface after another: a window, then the
        // water behind it. It ends at the first surface the ray scatters from.
        // A glossy bounce off a rough surface is light gathered for it, not a view: only a mirror-like one carries
        // the view on (VIEW_CHAIN_MAX_ROUGHNESS). Counted as a view whatever the roughness, the light off every wet
        // or polished floor was shaded as what the camera sees, with all the lights sampled in full, bounce after
        // bounce.
        // Nor one that carries next to nothing of the pixel: a pool reflects a wall whose pack makes it glossy, and
        // the wall reflects the pool again. Seen as a view, that pool in the reflection was shaded as the camera's
        // own - its light, the water texture's layer, every lamp's candidates, the view on into the water - for a
        // few hundredths of the pixel, and a pool before a wall cost 5 ms more than the open sea (13.5 ms against
        // 7.8 for the world pass, 1080p with DLSS Performance on an RTX 5070). Past the first surface of the view
        // (the camera's, or a branch's first ray) it goes on as light gathered, which crosses water untouched and
        // asks the radiance cache. A mirror, clear glass and water at a slant keep far more than that.
        viewChain = (b == startBounce || viewChain) &&
                    (leavingLobeType == 2u || throughLayer ||
                     (leavingLobeType == 1u && rayLoadMaterial(rayState).roughness < VIEW_CHAIN_MAX_ROUGHNESS)) &&
                    (b == startBounce || throughLayer ||
                     max(rayState.throughput.r, max(rayState.throughput.g, rayState.throughput.b)) >=
                         VIEW_CHAIN_MIN_THROUGHPUT);
        viewReflected = viewChain && (viewReflected || leavingLobeType == 1u);
        // Through glass or water, seen straight: the rain and the snow behind it are seen too, as the camera sees
        // them in the open (two streaks a pixel at most), for as long as the view goes straight on through what it
        // passes (the far face of a glass block, more glass). prepareSecondaryBase leaves the weather out of bounces,
        // whose random streaks speckled the light; a view is not light gathered.
        if (b == startBounce) { weatherView = viewChain && leavingLobeType == 2u; }
        throughLayer = false;
        bool weatherSeen = weatherView && weatherStreaks < 2;
        resetMainRay(rayState, b);
        // A view looks as far, and for the same things, after its tenth surface as after its first. By the count of its
        // steps the glass in front and the far side of a waterfall used them up, and what was seen past them had no
        // vanilla clouds, no particles and nothing further than 384 blocks.
        prepareSecondary(viewChain ? min(b, 1) : b, isHand, len, mask);
        if (viewChain && layersMet >= VIEW_LAYERS) { mask &= ~uint(CLOUD_MASK | PARTICLE_MASK); }
        if (weatherSeen) { mask |= WEATHER_MASK | PARTICLE_MASK; }
        // In first person a mirror-like view (wet ground, a puddle, water, a window) shows the player, as it does in
        // third person: their body is in the scene only while First Person Shadow is on. Light gathered by rough
        // bounces still leaves it out, so the body seen from within does not darken what is around the camera.
        // Only a view that was reflected: one that only went through a surface (down into the water the player stands
        // in) is still the player's own straight view, and showed their body under the surface.
        if (viewChain && viewReflected && isHand == 0 && worldUBO.isFirstPerson > 0) { mask |= PLAYER_MASK; }
#ifdef RADIANTE_HOOK_PLAYER_SHADOWS
        if (!viewChain && isHand == 0 && worldUBO.isFirstPerson > 0) { mask |= vptOwnBodyMask(RADIANTE_PLAYER_BOUNCE); }
#endif
        // What such a ray ends in is seen, not gathered as light; see the miss shader and the water medium.
        if (viewChain) { rayState.pad0 = RAY_VIEW_BOUNCE_MARK; }

        vec3 tracedOrigin = rayState.origin;
        vec3 tracedDirection = rayState.direction;
        mainRay = rayState;
        uint missId = VPT_WORLD_NO_VOLUMETRIC_MISS_INDEX;
        // The sky with its volumetric clouds for as long as this is a view, not at its first step only: through the two
        // sides of a waterfall, or in a mirror seen in the water, the sky had none.
        bool allowIndirectCloudMiss =
            (viewChain || firstBounceLobeType == 1u || firstBounceLobeType == 2u) &&
            rayUseIndirectVolumetricCloud(rayState);
        if (VPT_CAPTURE_VOLUMETRIC_CLOUD_INDIRECT != 0 && allowIndirectCloudMiss) {
            missId = VPT_WORLD_MISS_INDEX;
        }
        RADIANTE_DEBUG_COUNT_BOUNCE();
        bool probeMissed = false;
#if SHARC_QUERY && USE_SHARC
        // A deep bounce asks for its surface first and takes the cache's light there before anything is shaded, as
        // the radiance cache is meant to be read: what it holds for a surface is all the light leaving it, its own
        // glow and direct light included. Asked after the shading, as it was, the surface's direct light and shadow
        // rays were paid for and then counted next to the cache's, and its bounce sampled for nothing - the third
        // surface of a path cost as much as the first two, and 3 bounces as much as 4. Only where the cache has
        // nothing is the surface traced again and shaded in full. Not while the camera still sees the path (only mirrors
        // and glass so far): what it sees is never taken from the cache (sharcAllowQuery).
        bool cacheProbe = VPT_CACHE_DEEP_BOUNCES != 0 && b > startBounce && !viewChain && !isPrimaryCameraPath;
        if (cacheProbe) {
            MainRay probeStart = mainRay;
            mainRay.stateBits |= rayCacheProbeBit;
            VPT_TRACE_PATH(VPT_RAY_FLAGS, mask, 1, 1, missId, mainRay.origin, 0.001, mainRay.direction, len);
            bool answered = (mainRay.stateBits & rayCacheProbeAnsweredBit) != 0u;
            mainRay.stateBits &= ~(rayCacheProbeBit | rayCacheProbeAnsweredBit);
            if (answered) {
                SharcHitData probeHit;
                probeHit.positionWorld = tracedOrigin + tracedDirection * mainRay.hitT + vec3(worldUBO.cameraPos.xyz);
                probeHit.normalWorld = mainRay.normal;
                vec3 cachedRadiance = vec3(0.0);
                if (SharcGetCachedRadiance(sharcParameters, probeHit, cachedRadiance, false)) {
                    rayState = mainRay;
                    rayState.radiance += cachedRadiance * rayState.throughput;
                    sharcCacheHit = true;
                    sharcDebugBounceCount = max(sharcDebugBounceCount, b + 1);
                    break;
                }
                probeMissed = true;
                mainRay = probeStart;
                VPT_TRACE_PATH(VPT_RAY_FLAGS, mask, 1, 1, missId, mainRay.origin, 0.001, mainRay.direction, len);
            }
        } else
#endif
        {
            VPT_TRACE_PATH(VPT_RAY_FLAGS, mask, 1, 1, missId, mainRay.origin, 0.001, mainRay.direction, len);
        }
        rayState = mainRay;
#if VPT_NRD_SIGNALS
        if (g_transparentBranch || g_noteReflection) { noteSeen(rayState); }
#endif
        raySetIgnoreWaterSelf(rayState, false);
        // These a ray goes on through without it being a pass-through (world/clouds.rchit, transparent_only.rchit).
        throughLayer = viewChain && rayShouldContinue(rayState) && !rayIsPassThrough(rayState);
        if (throughLayer) { layersMet++; }
        if (weatherView) {
            if (!rayIsPassThrough(rayState)) {
                weatherView = false;
            } else if (rayLobeType(rayState) == RAY_LOBE_WEATHER) {
                weatherStreaks++;
            }
        }

        if (b == startBounce) {
            secondHitDistance = rayState.hitT;
            hasSecondHit = rayState.hitT != INF_DISTANCE;
#if VPT_RESTIR_GI != 0
            g_restirGiSecondNormal = hasSecondHit ? rayState.normal : vec3(0.0);
#endif
        }

        if (rayState.hitT != INF_DISTANCE) {
            MaterialInfo hitMat = rayLoadMaterial(rayState);
            vec3 hitWorldPos = tracedOrigin + tracedDirection * rayState.hitT;
#if SHARC_QUERY && USE_SHARC
            vec3 positionWorld = hitWorldPos + vec3(worldUBO.cameraPos.xyz);
            // Not where the ray only passed through (glass crossed by light on its way): nothing is cached there,
            // and what another surface in the same cell holds is not what lies behind the glass.
            if (!probeMissed && !rayIsPassThrough(rayState) &&
                sharcAllowQuery(isPrimaryCameraPath, VPT_CACHE_DEEP_BOUNCES != 0 && b > startBounce, rayState.hitT,
                                hitMat.roughness, rayLobeType(rayState), sharcParameters, positionWorld)) {
                SharcHitData sharcHitData;
                sharcHitData.positionWorld = positionWorld;
                sharcHitData.normalWorld = rayState.normal;
                vec3 cachedRadiance = vec3(0.0);
                if (SharcGetCachedRadiance(sharcParameters, sharcHitData, cachedRadiance, false)) {
                    sharcCacheHit = true;
                    rayState.radiance += cachedRadiance * rayState.throughput;
#if defined(RADIANTE_DEBUG_VIEW) && RADIANTE_DEBUG_VIEW == 14
                    g_radianteDebugSharc += cachedRadiance * rayState.throughput;
#endif
                    break;
                }
            }
            sharcDebugBounceCount = max(sharcDebugBounceCount, b + 1);
#endif
            // Seen straight through (the side of a waterfall the view crosses, see default.rchit): not a bounce.
            bool passedThrough = rayIsPassThrough(rayState);
            bool isPerfectMirrorOrTransparent =
                passedThrough || throughLayer || ((hitMat.roughness < 0.02) && (rayLobeType(rayState) != 0u));
            if (!isPerfectMirrorOrTransparent) { isPrimaryCameraPath = false; }
            bool mirrorBounce = false;
            if (!throughLayer && (passedThrough || (hitMat.roughness < 0.08 && rayLobeType(rayState) != 0u)) &&
                extraBounces < MIRROR_EXTRA_BOUNCES) {
                // Free for what the camera sees, mirror after mirror. Light gathered for a surface (the path has
                // scattered) gets GATHER_FREE_CROSSINGS of them and pays for the rest out of its budget: every
                // crossing was free, and in front of a waterfall or beside a pool the light of each bounce went in
                // and out of the water until the eight extra bounces were gone - paths three times as long as
                // anywhere else, each crossing shaded in full, and a wall of falling water cost six times the wall
                // behind it (42 ms against 7 for the world pass, filling a 4K screen).
                if (viewChain || gatherCrossings < GATHER_FREE_CROSSINGS) {
                    if (!viewChain) { gatherCrossings++; }
                    extraBounces++;
                    mirrorBounce = true;
                }
            }
        }

        // Behind water or glass, and in their reflection, what is seen gets one ray of gathered light and no more:
        // that ray's own direct light, and what the radiance cache holds where it lands. A pixel of water is two
        // views already (the reflection and what is under it), each lit in full where it ends; carried on for the
        // whole budget each, a screen of water traced three times the rays of a screen of stone and took the frame
        // from 7 ms to 20 and more. The bounces left out are the third and later of light that has already crossed
        // the water, tinted and dimmed by it.
        if (g_transparentBranch && !viewChain) { break; }

        // A chain of mirrors seen from the camera is not cut short at random: the reflection inside a reflection
        // would come out speckled. Its length is bounded by the mirror bounces allowed.
        if (b > 2 && !isPrimaryCameraPath) {
            float maxComponent = max(rayState.throughput.r, max(rayState.throughput.g, rayState.throughput.b));
            float rrProbability = min(maxComponent, 0.9);
            if (rand(rayState.seed) > rrProbability) { break; }
            rayState.throughput /= rrProbability;
        }
    }

    mainRay = rayState;
}

void traceTransparent(inout MainRay transparentRay,
                      int startBounce,
                      int isHand,
#if USE_SHARC && SHARC_QUERY
                      SharcParameters sharcParameters,
                      inout int sharcDebugBounceCount,
                      inout bool sharcDebugCacheHit,
#endif
                      out bool hasTransparentSecondHit,
                      out float transparentSecondHitDistance) {
    g_transparentBranch = true;
#if VPT_NRD_SIGNALS
    g_seen = SEEN_NONE;
#endif
    traceSecondary(transparentRay, startBounce, isHand,
#if USE_SHARC && SHARC_QUERY
                  sharcParameters, sharcDebugBounceCount, sharcDebugCacheHit,
#endif
                  hasTransparentSecondHit, transparentSecondHitDistance);
    g_transparentBranch = false;
}

#ifndef VPT_HAND_SAMPLES
#    define VPT_HAND_SAMPLES 3
#endif

/**
 * traceSecondary, several times from the same first hit, averaged. For the held item and hand: they sit right in
 * front of the camera, big on screen, and a map or a block held up shows every speck of one-sample noise that the
 * upscaler has not yet smoothed over. The first hit and its direct light are shared; only the bounces after it are
 * taken again. The sample count is configurable because large held items can cover much of the screen.
 */
void traceSecondaryAveraged(int samples,
                            int startBounce,
                            int isHand,
#if USE_SHARC && SHARC_QUERY
                            SharcParameters sharcParameters,
                            inout int sharcDebugBounceCount,
                            inout bool sharcDebugCacheHit,
#endif
                            out bool hasSecondHit,
                            out float secondHitDistance) {
    MainRay start = mainRay;
    MainRay path = start;
    traceSecondary(path, startBounce, isHand,
#if USE_SHARC && SHARC_QUERY
                  sharcParameters, sharcDebugBounceCount, sharcDebugCacheHit,
#endif
                  hasSecondHit, secondHitDistance);
    vec3 radiance = path.radiance;
    for (int i = 1; i < samples; ++i) {
        uint seed = path.seed;
        path = start;
        path.seed = seed;
        bool extraHit;
        float extraDistance;
        traceSecondary(path, startBounce, isHand,
#if USE_SHARC && SHARC_QUERY
                      sharcParameters, sharcDebugBounceCount, sharcDebugCacheHit,
#endif
                      extraHit, extraDistance);
        radiance += path.radiance;
    }
    path.radiance = radiance / float(max(samples, 1));
    mainRay = path;
}

#endif // VPT_PT_BOUNCE_GLSL
