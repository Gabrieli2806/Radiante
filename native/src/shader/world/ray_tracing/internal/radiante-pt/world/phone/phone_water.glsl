#ifndef VPT_PHONE_WATER_GLSL
#define VPT_PHONE_WATER_GLSL

// The surface of water with everything that moves it, as pt/pt_material.glsl has it: its waves, the rings of what swims in
// it (common/water_ripples.glsl) and of the rain. Water's sides stay flat. Its texture keeps its own colour, the biome's goes
// into the water under it. Returns how high the waves are there, for a pack (hooks/water_surface.glsl).
float phoneShapeWater(inout PhoneSurface s, vec3 direction, float width) {
    s.tint = vptSurfaceColour(s.stored / max(s.colour, vec3(0.05)));
    s.mat.albedo = clamp(s.colour, vec3(0.05), vec3(1.0));
    s.mat.f0 = vec3(0.02);
    s.mat.roughness = 0.01;
    s.mat.metallic = 0.0;
    s.mat.transmission = 1.0;
    s.mat.ior = 1.33;
    float height = 0.0;
    if (abs(s.face.y) <= 0.75) { return height; }
    vec3 place = s.position + vec3(worldUBO.cameraPos.xyz);
    if (VPT_WATER_SURFACE_MODE == 1u) {
        // Waves worked out rather than drawn; along the axes, as the top of water is always level.
        FftWaterSample waves = phoneWaves(vec2(place.x, -place.z));
        vec2 slope = waves.slope * VPT_WATER_WAVE_STRENGTH;
        s.normal = normalize(vec3(-slope.x, s.face.y, -slope.y));
        s.mat.roughness = clamp(0.005 + 0.012 * min(length(waves.slope), 0.45), 0.005, 0.022);
        height = waves.height;
    } else if (VPT_WATER_SURFACE_MODE == 2u && bedrockWaterAvailable()) {
        s.normal = phoneBedrockWaves(place, s.face, -direction, width);
    }
    vec2 rings = vptInteractiveRippleSlope(s.position, 0.0, width);
    if (dot(rings, rings) > 0.0) {
        s.normal = keepReflectionOutOfFace(vptApplyInteractiveRippleNormal(s.normal, s.face, rings), s.face, -direction);
        s.mat.roughness += 0.008 * min(length(rings), 1.5);
    }
    if (skyUBO.rainGradient > 0.01 && s.face.y > 0.5) {
        // Where Minecraft's sky light says it is open.
        s.normal = vptApplyRainRipples(s.normal, vptRainRippleSlope(vptRainSurfacePosition(s.position)),
                                       smoothstep(0.86, 1.0, s.light.y));
    }
    return height;
}

#endif // VPT_PHONE_WATER_GLSL
