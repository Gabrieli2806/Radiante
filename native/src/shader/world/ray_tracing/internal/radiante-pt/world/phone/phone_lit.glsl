#ifndef VPT_PHONE_LIT_GLSL
#define VPT_PHONE_LIT_GLSL

// The light on the surface a pixel shows, smoothed: the sun's and the soft light (lamps and what other surfaces send), for
// the picture (finish.comp) and for the light meter (meter.comp). Needs phone_light.glsl and phone_soft.glsl.

#ifndef PHONE_LAST
#    if FLUX_RAW_LIGHT
#        define PHONE_LAST PHONE_SOFT_NEW // Ray Reconstruction does the smoothing
#    else
#        define PHONE_LAST PHONE_SOFT_B
#    endif
#endif

// The soft light at a pixel, from the four cells around it.
vec3 phoneSoftLight(ivec2 pixel, PhoneSurface s) {
#if FLUX_RAW_LIGHT && PHONE_SOFT_SCALE == 1
    return imageLoad(phoneSoftImage, ivec3(pixel, PHONE_LAST)).rgb;
#else
    ivec2 cells = phoneSoftSize();
    vec2 at = (vec2(pixel) + 0.5) / float(PHONE_SOFT_SCALE) - 0.5;
    ivec2 corner = ivec2(floor(at));
    vec2 part = at - vec2(corner);
    float off = 1.5 * phoneReachOff(s.position);
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    vec3 any_ = vec3(0.0);
    float anyWeights = 0.0;
    [[dont_unroll]] for (int i = 0; i < 4; i++) {
        ivec2 step_ = ivec2(i & 1, i >> 1);
        ivec2 tap = clamp(corner + step_, ivec2(0), cells - 1);
        vec4 light = imageLoad(phoneSoftImage, ivec3(tap, PHONE_LAST));
        if (light.a <= 0.0) { continue; }
        vec2 share = mix(1.0 - part, part, vec2(step_)) + 0.05;
        float weight = share.x * share.y;
        vec4 there = imageLoad(phoneSoftImage, ivec3(tap, PHONE_SOFT_PLACE));
        if (phonePlaceMetal(there) != (phoneMetal(s))) { continue; }
        any_ += weight * light.rgb;
        anyWeights += weight;
        weight *= phoneSameSurface(s.position, s.face, off, there);
        sum += weight * light.rgb;
        weights += weight;
    }
    // A leaf's edge or a blade of grass no cell fell on takes what is around it.
    return weights > 1e-3 ? sum / weights : anyWeights > 0.0 ? any_ / anyWeights :
           phoneMetal(s) ? vec3(0.0) : phoneAmbient(s);
#endif
}

// How much of its soft light a surface sends to the eye, seen along `view` (from the surface). Metal's is that already. What is
// too rough to have a ray for its shine gives it as a share of the light from all around, which for a surface that rough is
// nearly the same light: without it stone and wood were darker than they are, most at a flat angle.
vec3 phoneSoftShare(PhoneSurface s, vec3 view) {
    if (phoneMetal(s)) { return vec3(1.0); }
    vec3 shine = s.mat.metallic <= 0.5 && s.mat.roughness > PHONE_SHINE_UNTIL ? reflectionAlbedoGuide(s.mat.f0, s.mat.roughness, dot(view, s.normal)) : vec3(0.0);
    return s.mat.albedo * (1.0 - s.mat.metallic) + shine * max(1.0 - s.mat.emission, 0.0);
}

// The sun's light at a pixel. Its one ray says all or nothing, and in a shadow's soft edge that is a scatter of the two.
// Where the edge is wide the pixel takes what the four by four pixels around it had over the last frames (sun_smooth.comp);
// where it is a few pixels across, the share of the four by four pixels around it, on the same face, that the sun reaches
// now: between them they ask for all of the sun (phoneEvenNoise). A shadow close to what throws it, and one far away on
// the picture, stay as sharp as they are.
vec3 phoneSunlight(ivec2 pixel, ivec2 size, PhoneSurface s, float travelled) {
    vec4 own = imageLoad(phoneLightImage, ivec3(pixel, PHONE_SUN));
    vec3 alone = own.rgb * phoneSunShare(own.a);
#if FLUX_RAW_LIGHT
    return alone;
#else
    if (own.r + own.g + own.b <= 0.0) { return alone; }
    ivec2 tiles = (size + PHONE_SHADE_TILE - 1) / PHONE_SHADE_TILE;
    vec2 at = (vec2(pixel) + 0.5) / float(PHONE_SHADE_TILE) - 0.5;
    ivec2 corner = ivec2(floor(at));
    vec2 part = at - vec2(corner);
    float least = 1.0;
    float most = 0.0;
    float stands = 0.0;
    float weights = 0.0;
    [[dont_unroll]] for (int i = 0; i < 4; i++) {
        ivec2 step_ = ivec2(i & 1, i >> 1);
        vec4 shade = imageLoad(phoneShadeImage, ivec3(clamp(corner + step_, ivec2(0), tiles - 1), PHONE_SHADE_SMOOTH));
        if (shade.a < 0.0) { continue; }
        vec2 share = mix(1.0 - part, part, vec2(step_));
        least = min(least, min(shade.r, min(shade.g, shade.b)));
        most = max(most, max(shade.r, max(shade.g, shade.b)));
        stands += share.x * share.y * phoneShadeOff(shade.a);
        weights += share.x * share.y;
    }
    stands /= max(weights, 1e-3);
    float reach = phoneShadeReach(stands, travelled, size);
    if (most <= 0.0 || least >= 1.0 || reach < 0.7) { return alone; }
    float off = phoneReachOff(s.position);
    float wide = smoothstep(0.5, 1.0, reach / float(PHONE_SHADE_TILE));
    vec3 far = vec3(0.0);
    if (wide > 0.0) {
        vec4 sum = vec4(0.0);
        [[dont_unroll]] for (int i = 0; i < 4; i++) {
            ivec2 step_ = ivec2(i & 1, i >> 1);
            ivec2 tap = clamp(corner + step_, ivec2(0), tiles - 1);
            vec4 shade = imageLoad(phoneShadeImage, ivec3(tap, PHONE_SHADE_SMOOTH));
            uvec4 place = imageLoad(phoneStateImage, ivec3(phoneShadePixel(tap, size), PHONE_SURFACE));
            if (shade.a < 0.0 || dot(phoneUnpackNormal(place.w), s.face) < 0.95 ||
                abs(dot(uintBitsToFloat(place.xyz) - s.position, s.face)) > 2.0 * off) { continue; }
            vec2 share = mix(1.0 - part, part, vec2(step_)) + 0.02;
            sum += share.x * share.y * vec4(shade.rgb, 1.0);
        }
        if (sum.a > 0.05) {
            far = own.rgb * (sum.rgb / sum.a);
        } else {
            wide = 0.0;
        }
    }
    if (wide >= 1.0) { return far; }
    uint face = imageLoad(phoneStateImage, ivec3(pixel, PHONE_SURFACE)).w;
    // The pixel is in the middle of them over two frames.
    int from = 1 + int(worldUBO.frameCounter & 1u);
    vec3 open = vec3(0.0);
    float taps = 0.0;
    [[dont_unroll]] for (int i = 0; i < 16; i++) {
        ivec2 way = ivec2(i & 3, i >> 2) - from;
        ivec2 tap = pixel + way;
        if (float(max(abs(way.x), abs(way.y))) > reach + 0.5 || any(lessThan(tap, ivec2(0))) ||
            any(greaterThanEqual(tap, size))) { continue; }
        uvec4 place = imageLoad(phoneStateImage, ivec3(tap, PHONE_SURFACE));
        float other = imageLoad(phoneLightImage, ivec3(tap, PHONE_SUN)).a;
        if (other == PHONE_NO_SUN || place.w != face || abs(dot(uintBitsToFloat(place.xyz) - s.position, s.face)) > off) { continue; }
        open += phoneSunShare(other);
        taps += 1.0;
    }
    return mix(taps > 0.0 ? own.rgb * (open / taps) : alone, far, wide);
#endif
}

#endif // VPT_PHONE_LIT_GLSL
