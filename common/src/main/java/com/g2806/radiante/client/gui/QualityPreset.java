package com.g2806.radiante.client.gui;

/**
 * Quick quality levels for the settings measured to cost frame time (one scene, same chunks, DLSS Ultra
 * Performance as the baseline at about 150 fps, or Balanced at about 80 for the shader settings): the DLSS mode
 * (Performance -45 %, Quality -65 %), light bounces (4 to 2: +55 %, 4 to 1: +130 %, with little visible change
 * outdoors and indoors), block light sampling (-20 %), volumetric fog (-10 %; 32 samples -30 % against 16),
 * render distance (24 chunks -30 % against 16), carved (parallax) surfaces and clouds (a few percent). The held
 * light and the first person shadow changed nothing measurable and are left out. Any of these changed by hand
 * afterwards shows as Custom.
 *
 * A level says how well Minecraft's look is drawn, never which look: the highest keeps the Vanilla clouds. Volumetric
 * clouds and realistic water are an extra of their own (SettingsChoices.realisticLook), which no level touches.
 */
enum QualityPreset {
    // Two bounces even at Low: with one, rooms lose the light that bounces off walls and ceilings and look flat.
    LOW("options.radiante.quality.low", 0, false, 0, true, 8, 2, false, 8, false, 1, 8, false),
    MEDIUM("options.radiante.quality.medium", 1, false, 1, true, 12, 2, false, 8, false, 1, 32, true),
    HIGH("options.radiante.quality.high", 2, true, 1, true, 16, 3, true, 16, true, 1, 64, true),
    ULTRA("options.radiante.quality.ultra", 3, true, 1, true, 24, 4, true, 24, true, 2, 128, true),
    CUSTOM("options.radiante.quality.custom", -1, false, 0, false, 0, 0, false, 0, false, 0, 0, false);

    final String key;
    final int dlssMode;
    final boolean volumetricFog;
    final int cloudMode;
    final boolean blockLights;
    final int renderDistance;
    final int bounces;
    final boolean parallax;
    final int fogSamples;
    // Radiante Flux's own, in place of the light bounces.
    final boolean fluxFullLight;
    final int fluxGatherRays;
    final int fluxCacheUpdates;
    final boolean fluxSharpReflections;

    QualityPreset(String key, int dlssMode, boolean volumetricFog, int cloudMode, boolean blockLights,
        int renderDistance, int bounces, boolean parallax, int fogSamples, boolean fluxFullLight, int fluxGatherRays,
        int fluxCacheUpdates, boolean fluxSharpReflections) {
        this.key = key;
        this.dlssMode = dlssMode;
        this.volumetricFog = volumetricFog;
        this.cloudMode = cloudMode;
        this.blockLights = blockLights;
        this.renderDistance = renderDistance;
        this.bounces = bounces;
        this.parallax = parallax;
        this.fogSamples = fogSamples;
        this.fluxFullLight = fluxFullLight;
        this.fluxGatherRays = fluxGatherRays;
        this.fluxCacheUpdates = fluxCacheUpdates;
        this.fluxSharpReflections = fluxSharpReflections;
    }

    // A phone's levels are its own: at a computer's, Low gave it more chunks than it starts with. Medium is what it starts
    // with (PhoneStart, FluxSettings.phoneDefault). They only set less: everything a computer has can be chosen there too.

    int chunks(boolean phone) {
        return phone ? new int[] {4, 6, 8, 10, 0}[ordinal()] : this.renderDistance;
    }

    boolean fog(boolean phone) {
        return phone ? this != LOW : this.volumetricFog;
    }

    int clouds(boolean phone) {
        return phone ? Math.min(ordinal(), 1) : this.cloudMode;
    }

    /** The step of the upscaler: on a phone the next one up is more than twice the pixels, so only for the highest. */
    int upscalerStep(boolean phone) {
        return phone ? this == ULTRA ? 1 : 0 : this.dlssMode;
    }

    boolean parallax(boolean phone) {
        return phone ? this == ULTRA : this.parallax;
    }

    boolean fluxFullLight(boolean phone) {
        return !phone && this.fluxFullLight;
    }

    int fluxGatherRays(boolean phone) {
        return phone ? Math.min(this.fluxGatherRays, 1) : this.fluxGatherRays;
    }

    int fluxCacheUpdates(boolean phone) {
        return phone ? this == LOW ? 4 : Math.min(this.fluxCacheUpdates, 8) : this.fluxCacheUpdates;
    }

    boolean fluxSharpReflections(boolean phone) {
        return !phone && this.fluxSharpReflections;
    }
}
