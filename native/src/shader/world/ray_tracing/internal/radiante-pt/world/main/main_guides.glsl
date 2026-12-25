// Part of main() in world/world.rgen: included there, in the middle of the function, and nowhere else. It is not a
// file of functions and has no include guard: it runs inside main() and shares its local variables with the parts
// before and after it.
//
// What the denoiser and the upscaler are handed besides the picture: the albedo guide of see-through glass, the
// guides faded into the medium the camera is in, and the first hit's light split into the images each pipeline reads
// (NRD's signals, or diffuse, specular, clear and refraction for DLSS Ray Reconstruction).

    if (useTransparentSplit) {
        // The denoiser's albedo guide for see-through glass is the colour light takes through it. Its texture albedo
        // times alpha was nearly black for clear glass and panes (alpha 0 where they are clear), and DLSS Ray
        // Reconstruction, dividing the picture by that guide, drew everything seen through them dark.
        vec3 transmissionGuide = clamp(viewGlassTint(firstHitMat.albedoValue.rgb, firstHitMat.albedoValue.a), 0.0, 1.0);
        // Water has no surface colour filter; absorption is integrated in its medium.
        if (firstHitWaterSurface) { transmissionGuide = vec3(1.0); }
        imageStore(diffuseAlbedoImage, pixel, vec4(transmissionGuide, 0.0));
        firstHitEmission += transparentFogAdditive;
        mainRay.radiance = transparentReflectionRadiance + transparentRefractionRadiance + firstHitEmission;
        // This replaces the radiance put together earlier: the glass's own reflection, traced apart, is put back
        // where the surface behind a pane is water. NRD takes it once through the emission image below.
        mainRay.radiance += glassReflectionRadiance;
        composeFogAdditive = vec3(0.0);
        composeFogTransmittance = -1.0;
    }

    // In lava or powder snow the denoiser's guides fade into the medium as the picture does. They were written for the
    // surface the ray hit, behind it, and DLSS Ray Reconstruction rebuilt that surface's texture and edges from them
    // through a medium that hid it. Where the medium hides everything the guides are the medium's: its colour, scaled
    // as the sky's guide is (by its brightest channel), no specular and no normal.
    if (cameraInMedium) {
        float mediumLevel = max(max(cameraMediumLight.r, max(cameraMediumLight.g, cameraMediumLight.b)), 1e-6);
        vec3 mediumGuide = clamp(cameraMediumLight / mediumLevel, 0.0, 1.0);
        vec3 surfaceGuide = psrHitSky ? mediumGuide : firstHitMat.albedoValue.rgb * firstHitMat.albedoValue.a;
        vec3 surfaceSpecular = psrHitSky ? vec3(0.0) : firstHitMat.f0;
        vec3 shown = cameraMediumTransmittance;
        imageStore(diffuseAlbedoImage, pixel, vec4(mix(mediumGuide, surfaceGuide, shown), 0.0));
        imageStore(specularAlbedoImage, pixel, vec4(surfaceSpecular * shown, 0.0));
        if (volumetricLightLuminance(shown) < 0.01) { imageStore(normalRoughnessImage, pixel, vec4(0.0)); }
    }

#if VPT_NRD_SIGNALS
    bool nrdSplit = false;
#endif
    if (!psrHitSky && isFirstHitNoisy) {
        if (useTransparentSplit) {
#if VPT_NRD_SIGNALS
            // Water, in NRD: the reflection and what lies under the surface are two views, and each goes to NRD as the
            // picture of the surface it shows, its colour divided out, at the depth and with the motion it appears to
            // have (nrd/prepare.comp). As one signal on the water's surface, the floor of a pool was filtered as a
            // reflection: its texture was gone, and both smeared as the camera moved. What the water's own signals do
            // not use holds the guides.
            vec3 mirrored = reflect(reflectionSeen.normal, normalize(firstHitNormal));
            vec3 surfaceAt = origin + orgDirection * selectedFirstHit.tracedDistance;
            vec3 reflectedAt = surfaceAt + orgDirection * reflectionSeen.distance;
            vec3 refractedAt = surfaceAt + orgDirection * refractionSeen.distance;
            float reflectedDepth = (worldUBO.cameraEffectedViewMat * vec4(reflectedAt, 1.0)).z;
            float refractedDepth = (worldUBO.cameraEffectedViewMat * vec4(refractedAt, 1.0)).z;
            vec2 reflectedMotion =
                computeCameraMotionVector(prevRelativeMVP, pixelCenter, vec4(reflectedAt + cameraDelta, 1.0));
            vec2 refractedMotion =
                computeCameraMotionVector(prevRelativeMVP, pixelCenter, vec4(refractedAt + cameraDelta, 1.0));
            // The light that is not the seen surface's (the water's glow and the pattern on it) stays out of the signal and
            // goes with the emission, less what the fog took of the whole: divided by the colour of a dark block it was
            // many times too strong, and leaked from there into the blocks beside it.
            vec3 reflectionBefore =
                reflectionSeen.before * clamp(transparentReflectionRadiance / max(reflectionTraced, vec3(1e-6)), 0.0, 1.0);
            vec3 refractionBefore =
                refractionSeen.before * clamp(transparentRefractionRadiance / max(refractionTraced, vec3(1e-6)), 0.0, 1.0);
            if (reflectionSeen.kind == SEEN_SURFACE) {
                transparentReflectionRadiance = max(transparentReflectionRadiance - reflectionBefore, vec3(0.0));
                firstHitEmission += reflectionBefore;
            }
            if (refractionSeen.kind == SEEN_SURFACE) {
                transparentRefractionRadiance = max(transparentRefractionRadiance - refractionBefore, vec3(0.0));
                firstHitEmission += refractionBefore;
            }
            // 2, plus 1 with a surface in the reflection, plus 2 with one under the water; the sky has no noise.
            float views = 2.0 + (reflectionSeen.kind == SEEN_SURFACE ? 1.0 : 0.0) +
                          (refractionSeen.kind == SEEN_SURFACE ? 2.0 : 0.0);
            imageStore(diffuseAlbedoImage, pixel, vec4(refractionSeen.albedo, 0.0));
            imageStore(specularAlbedoImage, pixel, vec4(octEncode(mirrored) * 0.5 + 0.5, 0.0, imageLoad(specularAlbedoImage, pixel).a));
            imageStore(firstHitDiffuseDirectLightImage, ivec2(pixel),
                       vec4(octEncode(refractionSeen.normal), refractedDepth, reflectedDepth));
            imageStore(firstHitDiffuseIndirectLightImage, ivec2(pixel), vec4(refractedMotion, reflectedMotion));
            imageStore(firstHitSpecularImage, ivec2(pixel),
                       vec4(storedRadiance(transparentReflectionRadiance), refractionSeen.bounce));
            imageStore(firstHitClearImage, ivec2(pixel), vec4(reflectionSeen.albedo, 0.0));
            imageStore(firstHitRefractionImage, ivec2(pixel),
                       vec4(storedRadiance(transparentRefractionRadiance), views));
#else
            imageStore(firstHitDiffuseDirectLightImage, ivec2(pixel), vec4(vec3(0.0), 1.0));
            imageStore(firstHitDiffuseIndirectLightImage, ivec2(pixel), vec4(vec3(0.0), 1.0));
            imageStore(firstHitSpecularImage, ivec2(pixel), vec4(storedRadiance(transparentReflectionRadiance), 1.0));
            imageStore(firstHitClearImage, ivec2(pixel), vec4(vec3(0.0), 0.0));
            imageStore(firstHitRefractionImage, ivec2(pixel),
                       vec4(storedRadiance(transparentRefractionRadiance), hasTransparentRefraction ? 1.0 : -1.0));
#endif
#if VPT_NRD_SIGNALS
        } else if (isFirstHitDiffuse || !isFirstHitTransparent) {
            // NRD's signals, apart (see clearNrdRecord): the glow goes to the channel NRD leaves as it is (the emission
            // image, below), where it stays sharp - in the diffuse signal it was blurred into a blob and then added a
            // second time; the direct light to the diffuse signal whichever lobe the bounce took (it used to go
            // wholly to the specular signal one frame in ten, which divided it by a reflectance of a few hundredths:
            // sparks on every lit wall); and the bounce's light to the signal of its lobe, with its length as the
            // hit distance NRD's diffuse filter is scaled by (none when it took the other lobe: NRD reconstructs it
            // from the neighbours).
            vec3 nrdBounce = max(mainRay.radiance - nrdFirstHitDirect - nrdEmission, vec3(0.0));
            float nrdHitDistance = hasSecondHit ? distFirstToSecond : NRD_MISS_HIT_DISTANCE;
            // Glass in front: its reflection is the picture of another surface, which NRD cleans as it does what lies
            // under water, by that surface's own guides (nrd/prepare.comp). It went with the emission, as it was
            // traced, and stood on the glass as sparks. The channels the signals leave free hold the guides: the
            // depth under -2 in the refraction's alpha, the motion in two alphas, the normal in eight bits.
            float glassDepth = 0.0;
            vec2 glassMotion = vec2(1.0);
            if (glassSeen.kind == SEEN_SURFACE) {
                vec3 glassNormal = normalize(g_glassReflectionDirection - orgDirection);
                vec3 mirroredNormal = reflect(glassSeen.normal, glassNormal);
                vec3 mirroredAt = g_glassReflectionOrigin + orgDirection * glassSeen.distance;
                glassDepth = max((worldUBO.cameraEffectedViewMat * vec4(mirroredAt, 1.0)).z, 0.01);
                glassMotion = computeCameraMotionVector(prevRelativeMVP, pixelCenter, vec4(mirroredAt + cameraDelta, 1.0));
                vec2 cell = round((octEncode(mirroredNormal) * 0.5 + 0.5) * 14.0);
                vec4 guide = imageLoad(diffuseAlbedoImage, pixel);
                imageStore(diffuseAlbedoImage, pixel, vec4(guide.rgb, (cell.x + cell.y * 15.0) / 255.0));
            }
            imageStore(firstHitDiffuseDirectLightImage, ivec2(pixel),
                       vec4(storedRadiance(nrdFirstHitDirect), glassMotion.x));
            imageStore(firstHitDiffuseIndirectLightImage, ivec2(pixel),
                       vec4(storedRadiance(isFirstHitDiffuse ? nrdBounce : vec3(0.0)),
                            isFirstHitDiffuse ? nrdHitDistance : 0.0));
            imageStore(firstHitSpecularImage, ivec2(pixel),
                       vec4(storedRadiance(isFirstHitDiffuse ? vec3(0.0) : nrdBounce), glassMotion.y));
            if (glassDepth > 0.0) {
                imageStore(firstHitClearImage, ivec2(pixel), vec4(glassSeen.albedo, 0.0));
                imageStore(firstHitRefractionImage, ivec2(pixel),
                           vec4(storedRadiance(glassReflectionRadiance), -2.0 - glassDepth));
                glassReflectionRadiance = vec3(0.0);
            } else {
                imageStore(firstHitClearImage, ivec2(pixel), vec4(vec3(0.0), 0.0));
                imageStore(firstHitRefractionImage, ivec2(pixel), vec4(vec3(0.0), 0.0));
            }
            nrdSplit = true;
#endif
        } else if (isFirstHitDiffuse) {
            imageStore(firstHitDiffuseDirectLightImage, ivec2(pixel), vec4(storedRadiance(firstHitDirectRadiance), 1.0));
            imageStore(firstHitDiffuseIndirectLightImage, ivec2(pixel), vec4(storedRadiance(firstHitIndirectRadiance), 1.0));
            imageStore(firstHitSpecularImage, ivec2(pixel), vec4(vec3(0.0), 1.0));
            imageStore(firstHitClearImage, ivec2(pixel), vec4(vec3(0.0), 0.0));
            imageStore(firstHitRefractionImage, ivec2(pixel), vec4(vec3(0.0), 0.0));
        } else if (isFirstHitRefraction) {
            imageStore(firstHitDiffuseDirectLightImage, ivec2(pixel), vec4(vec3(0.0), 1.0));
            imageStore(firstHitDiffuseIndirectLightImage, ivec2(pixel), vec4(vec3(0.0), 1.0));
            imageStore(firstHitSpecularImage, ivec2(pixel), vec4(vec3(0.0), 1.0));
            imageStore(firstHitClearImage, ivec2(pixel), vec4(vec3(0.0), 0.0));
            imageStore(firstHitRefractionImage, ivec2(pixel), vec4(storedRadiance(mainRay.radiance), 1.0));
        } else {
            imageStore(firstHitDiffuseDirectLightImage, ivec2(pixel), vec4(vec3(0.0), 1.0));
            imageStore(firstHitDiffuseIndirectLightImage, ivec2(pixel), vec4(vec3(0.0), 1.0));
            imageStore(firstHitSpecularImage, ivec2(pixel), vec4(storedRadiance(mainRay.radiance), 1.0));
            imageStore(firstHitClearImage, ivec2(pixel), vec4(vec3(0.0), 0.0));
            imageStore(firstHitRefractionImage, ivec2(pixel), vec4(vec3(0.0), isFirstHitTransparent ? -1.0 : 0.0));
        }
    } else {
        imageStore(firstHitDiffuseDirectLightImage, ivec2(pixel), vec4(vec3(0.0), 0.0));
        imageStore(firstHitDiffuseIndirectLightImage, ivec2(pixel), vec4(vec3(0.0), 0.0));
        imageStore(firstHitSpecularImage, ivec2(pixel), vec4(vec3(0.0), 0.0));
        // Half the alpha where something stands before the sky (smoke, a sign, a window): the clouds' own history
        // (volumetric_cloud/temporal.comp) is of the bare sky, and kept what drifted across it as a trail.
        bool bareSky = g_veilThrough >= 0.999 && all(greaterThan(g_passThroughTint, vec3(0.999)));
        imageStore(firstHitClearImage, ivec2(pixel),
                   vec4(storedRadiance(mainRay.radiance), psrHitSky && !bareSky ? 0.5 : 1.0));
        imageStore(firstHitRefractionImage, ivec2(pixel), vec4(vec3(0.0), 0.0));
    }
