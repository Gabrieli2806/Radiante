#ifndef VPT_LAVA_LOOK_GLSL
#define VPT_LAVA_LOOK_GLSL

// How lava and the light a glowing texel takes are shown, for the hit shaders and for the phone's tracer.

// How much of lava's colour its surface shows once the exposure is applied (linear, before
// the tone curve), and the share of its colour that is left to the light other things throw on it.
// At 0.8 lava came out darker than the ground it lit: a dim red goes through the tone mapper's filmic saturation,
// which takes its little green away, and the crust showed a dark crimson (148, 2, 0 on screen) where vanilla's
// texture is an orange red (203, 62, 8). Over white the tone mapper keeps the ratio of the channels (its chroma
// shoulder) instead of clipping them to a pale peach, so lava is shown bright: the crust a full orange red, the
// texture told apart by its yellow, as in Bedrock RTX and the shader packs it was compared with.
#ifndef LAVA_DISPLAY
#    define LAVA_DISPLAY 2.4
#endif
// How much yellower lava's hottest texels show than its texture has them: their green is raised by up to this share,
// in step with how far the texel's luminance is from LAVA_HOT_FROM to LAVA_HOT_TO (linear). Shown as bright as the
// crust, the bright swirls differ from it by their green alone, and vanilla's (230, 150, 53) read as a pale orange.
#ifndef LAVA_HOT_YELLOW
#    define LAVA_HOT_YELLOW 1.5
#endif
// The shares of that brightness and of that yellow the Nether keeps. Its tone mapper starts the shoulder early and
// holds the brightest channel lower (tone_mapping.frag's NETHER_SHOULDER_KNEE and NETHER_HUE_HOLD), so lava there
// was already shown nearer white: at the Overworld's brightness a sea of it went a pale salmon and its hot swirls a
// cream (230, 227, 90). At these shares it is a full orange with yellow swirls, and its crust no longer the dark
// crimson it was at 0.8.
#ifndef NETHER_LAVA_DISPLAY_SHARE
#    define NETHER_LAVA_DISPLAY_SHARE 0.6
#endif
#ifndef NETHER_LAVA_HOT_SHARE
#    define NETHER_LAVA_HOT_SHARE 0.4
#endif
#ifndef LAVA_HOT_FROM
#    define LAVA_HOT_FROM 0.15
#endif
#ifndef LAVA_HOT_TO
#    define LAVA_HOT_TO 0.5
#endif
// The share of the light round it a glowing texel shows (sampleSurfaceState).
#ifndef GLOW_LIT_SHARE
#    define GLOW_LIT_SHARE 0.2
#endif
#ifndef LAVA_LIT_SHARE
#    define LAVA_LIT_SHARE 0.1
#endif
// How much brighter lava's light texels glow than its dark ones: each texel's glow goes with its luminance to this
// power, against a mid texel of vanilla lava (LAVA_HEAT_MID, linear). At one steady glow every texel of the sheet
// came out at nearly the same brightness, held by the tone mapper's shoulder: its red was the same everywhere and
// only a green crushed by the grading told the texels apart. Lava read as one flat red at night, and by day its
// bright texels as pale patches. Hot texels now glow past the shoulder, which keeps their hue, and show yellow and
// orange over a darker red crust. The mid texel is Vanilla RTX's (its median, 0.205): at 0.25, above it, most of the
// sheet glowed under LAVA_DISPLAY and lava read dark for what it is.
#ifndef LAVA_HEAT
#    define LAVA_HEAT 1.0
#endif
#ifndef LAVA_HEAT_MID
#    define LAVA_HEAT_MID 0.2
#endif
// The share of its glow a surface shows in the Nether (pt/pt_material.glsl says why).
#ifndef NETHER_GLOW_SCALE
#    define NETHER_GLOW_SCALE 0.5
#endif

// Lava as a self-lit sheet; see pt_shade_default.glsl. Radiante PT has the meter that tells the exposure here
// (lightMeter, which the including shader binds).
void shapeLava(inout vec3 albedo, inout vec3 f0, inout vec3 tint, inout float emission) {
    float exposure = 1.0;
    if (lightMeter.bedrockMeter.w == 1.0) {
        float minEV = lightMeter.daylight.w < 0.0 ? -4.0 : -1.0; // As exposure.comp holds it.
        exposure = exp2(clamp(lightMeter.bedrockMeter.x, minEV, 6.0) + log2(clamp(lightMeter.daylight.y, 0.05, 1.0)));
    }
    albedo *= LAVA_LIT_SHARE;
    f0 *= LAVA_LIT_SHARE;
    bool nether = worldUBO.skyType == 0;
    float luminance = luminance709(tint);
    // Held to a range: a pack's lava with a far darker or brighter texture is not taken to black or to white.
    float heat = clamp(pow(max(luminance, 1e-4) / LAVA_HEAT_MID, LAVA_HEAT), 0.2, 6.0);
    float hot = clamp((luminance - LAVA_HOT_FROM) / (LAVA_HOT_TO - LAVA_HOT_FROM), 0.0, 1.0);
    tint.g *= 1.0 + LAVA_HOT_YELLOW * (nether ? NETHER_LAVA_HOT_SHARE : 1.0) * hot;
    float display = LAVA_DISPLAY * (nether ? NETHER_LAVA_DISPLAY_SHARE : 1.0);
    emission = display * heat / (max(exposure, 1e-3) * VPT_BEDROCK_SEEN_EMISSION * max(worldUBO.emissionBrightness, 1e-3));
}

#endif // VPT_LAVA_LOOK_GLSL
