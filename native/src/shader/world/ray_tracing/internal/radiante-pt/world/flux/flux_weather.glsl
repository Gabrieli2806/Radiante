#ifndef VPT_FLUX_WEATHER_GLSL
#define VPT_FLUX_WEATHER_GLSL

// Rain, snow and footprints on the surface seen (common/rain_wetness.glsl). How much of each
// lies there is worked out in passes of their own before the surface's (weather.comp), which only lays it on: together they
// are more than one of Flux's shaders may hold.

// Whether any weather is on the ground, or was a while ago. A pack may put some there in any weather.
bool fluxWeatherLies() {
#ifdef RADIANTE_HOOK_WEATHER_SURFACE_DEFAULT
    return skyUBO.rainWetness.x > 1e-4 || skyUBO.rainGradient > 0.01;
#else
    return true;
#endif
}

// Whether any can lie on a surface: not on water, glass and what falls itself.
bool fluxTakesWeather(FluxSurface s) {
    return !radianteIsWater(s.flags) && !radianteIsGlass(s.flags) && !radianteIsRain(s.flags) && !radianteIsSnowfall(s.flags) &&
           !radianteIsHeld(s.flags) && !fluxIsPortal(s.group) && s.vertexGlow >= VPT_OWN_COLOURS_MARK;
}

// Whether snow can. Not on what walks there, which is lit as things drawn on their own are.
bool fluxTakesSnow(FluxSurface s) { return !radianteIsHeld(s.flags) && !hasOverlay(s.flags); }

// 1 on grass and earth, which soak the water up: the surfaces the biome tints.
float fluxPorous(FluxSurface s) { return any(lessThan(s.colour, vec3(0.98))) ? 1.0 : 0.0; }

#ifdef FLUX_IN_FULL
#    if FLUX_IN_FULL
// Snow on an animal, a monster or a player, on what looks up of it: a head, a back, shoulders. Whole pixels of its own
// texture, which go where the body goes, the deeper in clumps of two the longer it has snowed on it.
void fluxSnowOnBody(inout FluxSurface s, float amount) {
    if (s.mode != ALPHA_MODE_OPAQUE && s.mode != ALPHA_MODE_CUTOUT) { return; }
    if (s.mat.emission > 0.02 || s.vertexGlow < VPT_OWN_COLOURS_MARK) { return; }
    float up = smoothstep(0.35, 0.8, s.face.y);
    if (up <= 0.0) { return; }
    uvec2 pixel = uvec2(floor(g_fluxUv * g_fluxTexels));
    uint one = xxhash32(uvec3(pixel, 7u));
    uint clump = xxhash32(uvec3(pixel >> 1u, 11u));
    float rank = 0.4 * float(one & 1023u) / 1023.0 + 0.6 * float(clump & 1023u) / 1023.0;
    if (rank * 0.9 + 0.05 >= amount * up) { return; }
    float shade = 0.93 + 0.07 * float((one >> 10u) & 255u) / 255.0;
    s.mat.albedo = vec3(0.90, 0.93, 0.97) * shade;
    s.mat.metallic = 0.0;
    s.mat.roughness = 0.75;
    s.mat.f0 = vec3(0.03);
    s.tint = s.mat.albedo;
    s.normal = s.face;
}

void fluxLayWeather(inout FluxSurface s, vec3 direction, float width) {
    if (!fluxTakesWeather(s)) { return; }
    bool upward = s.face.y >= 0.5;
    vec3 place = vptRainSurfacePosition(s.position);
    vec3 dry = s.mat.albedo;
    // Wetness, puddle, frost, snow.
    vec4 lies = fluxWeatherLies() ? imageLoad(fluxLightImage, ivec3(ivec2(gl_GlobalInvocationID.xy), FLUX_SUN)) : vec4(0.0);
    // Footprints, in any weather: those in sand and mud, and the wet ones of feet out of the water.
    VptSnowPrints prints = VptSnowPrints(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
    if (upward && skyUBO.snowPrintControl.x > 0.5 && fluxTakesSnow(s)) { prints = vptSnowPrints(place); }
    // The snow is stepped through to the ground in a print, or melted round what warms it.
    lies.zw *= 1.0 - vec2(prints.melt, max(0.85 * prints.clear, prints.melt));
    if (lies.x > 0.0) {
        vptApplyGroundWetness(s.mat, lies.x, !upward);
        s.normal = fluxNormalize(mix(s.normal, s.face, lies.x * 0.7), s.face);
    }
    if (lies.y > 0.0) {
        vptApplyPuddle(s.mat, lies.y, fluxPorous(s));
        s.normal = vptApplyRainRipples(fluxNormalize(mix(s.normal, s.face, lies.y), s.face), vptRainRippleSlope(place),
                                       lies.y * PUDDLE_RIPPLES);
        // The rings of steps in it.
        vec2 rings = vptInteractiveRippleSlope(place, 1.0, width) * lies.y;
        if (dot(rings, rings) > 0.0) {
            s.normal = keepReflectionOutOfFace(vptApplyInteractiveRippleNormal(s.normal, s.face, rings), s.face, -direction);
        }
    }
    if (lies.z > 0.0 || lies.w > 0.0) {
        vptApplySnowFrost(s.mat, place, lies.z, lies.w, upward);
        s.normal = fluxNormalize(mix(s.normal, s.face, clamp(lies.w * 0.8 + lies.z * 0.25, 0.0, 0.88)), s.face);
    }
#        ifndef RADIANTE_HOOK_FOOTPRINTS_DEFAULT
    hookFootprints(prints.soft, prints.packed, prints.slush, prints.snow, prints.wet, prints.rim, s.position, s.flags);
    prints.soft = clamp(prints.soft, 0.0, 1.0);
    prints.packed = clamp(prints.packed, 0.0, 1.0);
    prints.slush = clamp(prints.slush, 0.0, 1.0);
    prints.snow = clamp(prints.snow, 0.0, 1.0);
    prints.wet = clamp(prints.wet, 0.0, 1.0);
    prints.rim = clamp(prints.rim, 0.0, 1.0);
#        endif
    float cover = max(max(prints.slush, prints.snow), prints.wet * 0.6);
    if (prints.packed > 0.0 || cover > 0.0 || prints.soft > 0.0) {
        vptApplySnowPrints(s.mat, prints, dry);
        s.normal = fluxNormalize(mix(s.normal, s.face, cover * 0.8), s.face);
    }
}
#    endif
#endif

#endif // VPT_FLUX_WEATHER_GLSL
