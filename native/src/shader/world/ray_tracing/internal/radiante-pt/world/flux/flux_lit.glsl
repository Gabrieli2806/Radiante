#ifndef VPT_FLUX_LIT_GLSL
#define VPT_FLUX_LIT_GLSL

// The light on the surface a pixel shows, smoothed: the sun's and the soft light (lamps and what other surfaces send), for
// the picture (finish.comp) and for the light meter (meter.comp). Needs flux_light.glsl and flux_soft.glsl.

#ifndef FLUX_LAST
#    if FLUX_RAW_LIGHT
#        define FLUX_LAST FLUX_SOFT_NEW // Ray Reconstruction does the smoothing
#    else
#        define FLUX_LAST FLUX_SOFT_B
#    endif
#endif

// The soft light at a pixel, from the four cells around it.
vec3 fluxSoftLight(ivec2 pixel, FluxSurface s) {
#if FLUX_RAW_LIGHT && FLUX_SOFT_SCALE == 1
    return imageLoad(fluxSoftImage, ivec3(pixel, FLUX_LAST)).rgb;
#else
    ivec2 cells = fluxSoftSize();
    vec2 at = (vec2(pixel) + 0.5) / float(FLUX_SOFT_SCALE) - 0.5;
    ivec2 corner = ivec2(floor(at));
    vec2 part = at - vec2(corner);
    float off = 1.5 * fluxReachOff(s.position);
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    vec3 any_ = vec3(0.0);
    float anyWeights = 0.0;
    [[dont_unroll]] for (int i = 0; i < 4; i++) {
        ivec2 step_ = ivec2(i & 1, i >> 1);
        ivec2 tap = clamp(corner + step_, ivec2(0), cells - 1);
        vec4 light = imageLoad(fluxSoftImage, ivec3(tap, FLUX_LAST));
        if (light.a <= 0.0) { continue; }
        vec2 share = mix(1.0 - part, part, vec2(step_)) + 0.05;
        float weight = share.x * share.y;
        vec4 there = imageLoad(fluxSoftImage, ivec3(tap, FLUX_SOFT_PLACE));
        if (fluxPlaceMetal(there) != (fluxMetal(s))) { continue; }
        any_ += weight * light.rgb;
        anyWeights += weight;
        weight *= fluxSameSurface(s.position, s.face, off, there);
        sum += weight * light.rgb;
        weights += weight;
    }
    // A leaf's edge or a blade of grass no cell fell on takes what is around it.
    return weights > 1e-3 ? sum / weights : anyWeights > 0.0 ? any_ / anyWeights :
           fluxMetal(s) ? vec3(0.0) : fluxAmbient(s);
#endif
}

// How much of its soft light a surface sends to the eye, seen along `view` (from the surface). Metal's is that already. What is
// too rough to have a ray for its shine gives it as a share of the light from all around, which for a surface that rough is
// nearly the same light: without it stone and wood were darker than they are, most at a flat angle.
vec3 fluxSoftShare(FluxSurface s, vec3 view) {
    if (fluxMetal(s)) { return vec3(1.0); }
    vec3 shine = s.mat.metallic <= 0.5 && s.mat.roughness > FLUX_SHINE_UNTIL ? reflectionAlbedoGuide(s.mat.f0, s.mat.roughness, dot(view, s.normal)) : vec3(0.0);
    return s.mat.albedo * (1.0 - s.mat.metallic) + shine * max(1.0 - s.mat.emission, 0.0);
}

// The sun's light at a pixel, by the share of the sun it had over the last frames (sun_settle.comp). One that has not looked long
// takes after those beside it on the same face.
vec3 fluxSunlight(ivec2 pixel, ivec2 size, FluxSurface s, float travelled) {
    vec4 own = imageLoad(fluxLightImage, ivec3(pixel, FLUX_SUN));
#if FLUX_RAW_LIGHT
    return own.rgb * fluxSunShare(own.a);
#else
    if (own.r + own.g + own.b <= 0.0) { return vec3(0.0); }
    int turn = fluxShadeTurn(worldUBO.frameCounter);
    vec4 shade = imageLoad(fluxShadeImage, ivec3(pixel, turn));
    if (shade.a >= 12.0) { return own.rgb * shade.rgb; }
    uint face = imageLoad(fluxStateImage, ivec3(pixel, FLUX_SURFACE)).w;
    float off = fluxReachOff(s.position);
    vec4 sum = vec4(shade.rgb, 1.0) * max(shade.a, 0.01);
    [[dont_unroll]] for (int i = 0; i < 25; i++) {
        ivec2 way = ivec2(i % 5, i / 5) - 2;
        ivec2 tap = pixel + way;
        if (i == 12 || any(lessThan(tap, ivec2(0))) || any(greaterThanEqual(tap, size))) { continue; }
        vec4 other = imageLoad(fluxShadeImage, ivec3(tap, turn));
        uvec4 place = imageLoad(fluxStateImage, ivec3(tap, FLUX_SURFACE));
        if (other.a < 1.0 || place.w != face || abs(dot(uintBitsToFloat(place.xyz) - s.position, s.face)) > off) { continue; }
        sum += min(other.a, 4.0) * (1.0 - shade.a / 12.0) * vec4(other.rgb, 1.0);
    }
    return own.rgb * (sum.rgb / sum.a);
#endif
}

#endif // VPT_FLUX_LIT_GLSL
