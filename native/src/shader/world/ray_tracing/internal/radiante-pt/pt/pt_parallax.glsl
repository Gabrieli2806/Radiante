#ifndef VPT_PT_PARALLAX_GLSL
#define VPT_PT_PARALLAX_GLSL

// Height-map parallax: the traces through a carved texture (primary, shadow and bounce), and at the primary hit
// the first carved surface the view meets plus the outer-edge probe that lets the view go past a carved-away
// corner. Moved out of the default closest-hit shader unchanged; the hit is read through g_hit.

vec3 basePlaneWorldPosAtUv(vec2 uv,
                           vec2 referenceUv,
                           vec3 referenceWorldPos,
                           vec3 dPduWorld,
                           vec3 dPdvWorld) {
    vec2 uvOffset = uv - referenceUv;
    return referenceWorldPos + dPduWorld * uvOffset.x + dPdvWorld * uvOffset.y;
}

void initVanillaParallaxMiss(vec2 uv, float depth, vec3 baseNormal, out HeightMapHit hit) {
    hit.hit = false;
    hit.sideWall = false;
    hit.edgeWall = false;
    hit.t = INF_DISTANCE;
    hit.uv = uv;
    hit.depth = depth;
    hit.geometricNormal = baseNormal;
}

bool traceLocalHeightIntersectionAndExit(int normalTextureID,
                                         vec2 atlasUvMin,
                                         vec2 atlasUvMax,
                                         vec3 dPduWorld,
                                         vec3 dPdvWorld,
                                         vec3 baseGeoNormal,
                                         float maxDepthWorld,
                                         SampledSurface surface,
                                         vec3 worldDir,
                                         int maxTraceSteps,
                                         out HeightMapHit hit,
                                         out vec2 exitUv,
                                         out float exitDepth,
                                         out float exitDistance) {
    ivec2 heightMapSize = textureSize(textures[nonuniformEXT(normalTextureID)], 0);
    if (normalTextureID < 0 || maxDepthWorld <= heightMapMinWorldDepth) { return false; }
    if (heightMapSize.x <= 0 || heightMapSize.y <= 0) { return false; }
    vec2 traceAtlasUvMin = heightMapInnerMinUV(atlasUvMin, atlasUvMax, heightMapSize);
    vec2 traceAtlasUvMax = heightMapInnerMaxUV(atlasUvMin, atlasUvMax, heightMapSize);
    vec2 traceSurfaceUv = surface.edgeWall ? clamp(surface.uv, traceAtlasUvMin, traceAtlasUvMax) : surface.uv;

    initVanillaParallaxMiss(traceSurfaceUv, surface.depth, baseGeoNormal, hit);
    exitUv = traceSurfaceUv;
    exitDepth = surface.depth;
    exitDistance = 0.0;

    float startBias = 2.0 * heightMapTraceBias;
    vec2 rateUV = directionToRateUv(worldDir, dPduWorld, dPdvWorld);
    float depthRate = dot(worldDir, -baseGeoNormal);
    vec2 uv = traceSurfaceUv + rateUV * startBias;
    float depth = surface.depth + depthRate * startBias;
    if (dot(surface.geometricNormal, baseGeoNormal) > 0.5 && depthRate < 0.0) {
        depth = min(depth, surface.depth - startBias);
    }

    uint samplingMode = VPT_PBR_SAMPLING_MODE;
    if (samplingMode == 0u && shouldFallbackNearestSecondaryToBilinear(worldDir, baseGeoNormal)) { samplingMode = 1u; }
    // A ray on its way out is followed until it leaves the layer, one going down for a few texels. Told apart by the
    // limits, not by a trace each: every trace written here is a whole loop more in the largest shader there is, whose
    // compile on a first start is counted in gigabytes.
    bool goingOut = depthRate < -1e-6;
    int stepLimit = goingOut ? heightMapNearestMaxSteps : maxTraceSteps;
    float distanceLimit = goingOut ? max(depth / -depthRate, 0.0) : INF_DISTANCE;
    if (traceHeightMap(textures[nonuniformEXT(normalTextureID)], traceAtlasUvMin, traceAtlasUvMax, uv, depth, worldDir,
                       dPduWorld, dPdvWorld, baseGeoNormal, maxDepthWorld, stepLimit, distanceLimit, samplingMode,
                       hit)) {
        return true;
    }

    if (depthRate >= -1e-6) { return true; }

    float exitT = max(depth / -depthRate, 0.0);
    exitUv = clamp(uv + rateUV * exitT, traceAtlasUvMin, traceAtlasUvMax);
    exitDepth = 0.0;
    exitDistance = exitT;
    return false;
}

// The carved surface the view meets first, when the face is traced (traceLocalHeight); the flat face otherwise.
HeightMapHit ptParallaxInitialHit(bool traceLocalHeight,
                                  TextureMapEntry textureMap,
                                  vec2 textureUV,
                                  vec2 atlasUvMin,
                                  vec2 atlasUvMax,
                                  vec3 dPduWorld,
                                  vec3 dPdvWorld,
                                  vec3 baseGeoNormal,
                                  float maxDepthWorld) {
    HeightMapHit initialHit;
    initialHit.hit = false;
    initialHit.sideWall = false;
    initialHit.edgeWall = false;
    initialHit.t = 0.0;
    initialHit.uv = textureUV;
    initialHit.depth = 0.0;
    initialHit.geometricNormal = baseGeoNormal;
    if (traceLocalHeight) {
        HeightMapHit tracedInitialHit;
        gParallaxDetectEdges = worldUBO.parallaxTransparentEdges != 0u;
        if (traceHeightMap(textures[nonuniformEXT(textureMap.normal)], atlasUvMin, atlasUvMax, textureUV, 0.0,
                           g_hit.rayDir, dPduWorld, dPdvWorld, baseGeoNormal, maxDepthWorld,
                           VPT_PARALLAX_PRIMARY_MAX_STEPS, INF_DISTANCE, VPT_PBR_SAMPLING_MODE, tracedInitialHit)) {
            initialHit = tracedInitialHit;
        }
        gParallaxDetectEdges = false;
    }
    return initialHit;
}

// Whether the view reached a carved-away outer edge and has been sent on past it (the hit is then a pass-through
// and the shading stops here). Otherwise an edge hit is turned back into the flat border.
bool ptParallaxEdgePassThrough(inout HeightMapHit initialHit, vec3 baseGeoNormal) {
    if (initialHit.edgeWall) {
        // The ray reached the edge of this face below its carved surface. At an outer edge, with air past it, that
        // corner is carved away too: the ray goes on and shows what is behind. Between two blocks the next face
        // carries on instead, so there the edge keeps the border's colour. The two are told apart by the block's
        // own face around the corner: Minecraft only keeps it where nothing covers it.
        vec3 edgePos = g_hit.planeHitWorldPos + g_hit.rayDir * initialHit.t;
        vec3 outward = -initialHit.geometricNormal;
        shadowRay.radiance = vec3(0.0);
        shadowRay.throughput = vec3(1.0);
        shadowRay.insideBoat = 0u;
        shadowRay.pad0 = BLOCK_LIGHT_QUERY;
        traceRayEXT(topLevelAS, VPT_RAY_FLAGS, WORLD_MASK, 0, 0, 0, edgePos - outward * 0.005, 0.0001, outward,
                    0.02, 1);
        shadowRay.pad0 = 0u;
        bool outerEdge = shadowRay.radiance.r < 0.5;
        if (outerEdge) {
            mainRay.hitT = g_hit.hitT + initialHit.t;
            mainRay.coneWidth += mainRay.hitT * mainRay.coneSpread;
            // Past the corner face along its normal, not just along the ray: a ray grazing that face would
            // otherwise start on its inner side and hit it from within.
            mainRay.origin = edgePos + outward * 0.003 + g_hit.rayDir * 0.001;
            ptClearReflectionRequest();
            mainRay.hasPrevScenePos = 0u;
            ptStoreMaterial(vec4(1.0), vec3(0.04), 1.0, 0.0, 1.0, 1.0, 0.0);
            raySetNoisy(mainRay, false);
            raySetContinue(mainRay, true);
            raySetPassThrough(mainRay, true);
            raySetStop(mainRay, false);
            return true;
        }
        initialHit.sideWall = false;
        initialHit.edgeWall = false;
        initialHit.geometricNormal = baseGeoNormal;
    }
    return false;
}

#endif // VPT_PT_PARALLAX_GLSL
