package com.g2806.radiante.client.gui;

import com.g2806.radiante.client.addon.AddonImpl;
import com.g2806.radiante.client.addon.AddonRegistry;
import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.render.FrameGeneration;
import com.g2806.radiante.client.render.OutputResolution;
import com.g2806.radiante.client.render.RadianteRenderer;
import com.g2806.radiante.client.pipeline.FluxSettings;
import com.g2806.radiante.client.pipeline.Pipeline;
import com.g2806.radiante.client.pipeline.PipelineBuild;
import com.g2806.radiante.client.pipeline.PipelineSettings;
import com.g2806.radiante.client.pipeline.PipelineShaderPack;
import com.g2806.radiante.client.pipeline.RtAttributes;
import com.g2806.radiante.client.pipeline.Presets;
import com.g2806.radiante.compat.VersionCompat;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.chat.Component;

/**
 * What is chosen on the settings screen and not applied yet: every value a row holds until Apply or Done, read from
 * what is applied the first time it is needed. The quality levels and Reset to Defaults, which set several of them
 * at once, are here, and so is applying them all. This is the lowest of the three classes the settings screen is
 * written as, each on top of the last; the rows that show and change these values are {@link SettingsRows}, and the
 * screen itself is {@link RadianteOptionsScreen}.
 */
abstract class SettingsChoices extends VersionCompat.DrawnScreen {

    /** Radiante Flux chosen rather than the path tracer; null until read. Whether it draws is {@link #flux()}'s to say. */
    private Boolean pendingFlux;
    /** Whether the GPU and the shader pack in use let Flux draw; null until read. */
    private Boolean fluxCanDraw;
    Presets pendingPreset;
    /** A pipeline picked that needs a download or a restart first: shown, with Install / Restart below, not applied. */
    Presets shownPreset;
    String pendingDlssMode;
    /**
     * DLSS Ray Reconstruction on or off; null until read. The selector has one DLSS entry: with this off it applies
     * as RT_NRD_DLSS, where NRD (or Flux itself) denoises and DLSS only upscales.
     */
    Boolean pendingRayReconstruction;
    /** FSR or XeSS render resolution mode; null when neither is in the pipeline. */
    String pendingUpscalerMode;
    /** The Custom upscaling mode is chosen: the render resolution is the percentage below, not a mode's. */
    boolean pendingCustomScale;
    /** Render resolution of the Custom mode, in percent of the screen. */
    Integer pendingRenderScale;
    /** Entry of the mode lists that stands for the Custom mode; it is never written to the pipeline. */
    static final String CUSTOM_MODE = "options.radiante.upscaler_mode.custom";
    int pendingGeneratedFrames = Options.frameGeneration ? Options.generatedFrames : 0;
    int pendingFrameGenerationBackend = Options.frameGenerationBackend;
    String pendingCloudMode;
    int pendingChunkThreads = Options.chunkBuildingThreads;
    int pendingChunkBatchSize = Options.chunkBuildingBatchSize;
    int pendingChunkTotalBatches = Options.chunkBuildingTotalBatches;
    boolean pendingChunkAuto = Options.chunkBuildingAuto;
    boolean pendingCollectEmission = Options.collectChunkEmission;
    boolean pendingDebugLogging = Options.debugLogging;
    /** The debug view chosen on the Debug section and not applied yet; null when untouched. */
    String pendingDebugView;
    /** The GPU pass timings on the F3 screen as chosen on the Debug section and not applied yet; null when untouched. */
    Boolean pendingGpuTimings;
    boolean pendingBiomeAmbiance = Options.biomeAmbiance;
    boolean pendingFirstPersonShadow = Options.firstPersonShadow;
    int pendingEntityLightReach = Options.entityLightReach;
    int pendingBiomeAmbianceStrength = Options.biomeAmbianceStrength;
    Boolean pendingVolumetricFog;
    Boolean pendingMotionBlur;
    static final String SEAMLESS_SCOPE = "render_pipeline.module.ray_tracing.attribute.seamless_glass_scope";
    Boolean pendingCloudShadows;
    String pendingSeamlessScope;
    Boolean pendingRestir;
    Boolean pendingRestirGi;
    /**
     * radiante-pt's default for restir_gi (configs.json), what Reset puts back. Off: behind DLSS Ray Reconstruction its
     * reuse leaves dark lines along corners and blotches while the camera moves.
     */
    private static final Boolean RESTIR_GI_DEFAULT = Boolean.FALSE;
    Boolean pendingFroxelFog;
    Boolean pendingSeamlessGlass;
    // Plain on/off shader pack settings (light grid, cached deep bounces), by attribute; absent until read.
    java.util.Map<String, Boolean> pendingPackToggles = new java.util.HashMap<>();
    // Shader pack settings that cost frame time; null until read from the pipeline, or when the pack lacks them.
    Integer pendingBounces;
    Boolean pendingParallax;
    Boolean pendingBedrockAtmosphere;
    Integer pendingFogSamples;
    Boolean pendingDepthOfField;
    int pendingReflexMode = Options.reflexMode;
    /** Numeric pipeline settings, read once per screen; a setting the pipeline lacks has no entry. */
    java.util.EnumMap<Tunable, Integer> pendingTunables;
    PictureStyle.ToneMethod pendingToneMethod;
    Component autoTuneNotice;
    boolean applied;
    /**
     * The values the picture's sliders (the tone mapping module's, which the renderer takes live) had before they
     * were shown live on this visit: moved, they are written and pushed at once, so the picture behind the screen
     * shows them; Undo puts these back. Shared by the screens of one visit, as the staged values are.
     */
    java.util.Map<Tunable, Integer> previewOriginals = new java.util.EnumMap<>(Tunable.class);

    /** Shows a picture slider's value now, behind the screen (previewOriginals). */
    void previewLive(Tunable tunable, int steps) {
        if (!Pipeline.TONE_MAPPING_MODULE_NAME.equals(tunable.module)) {
            return;
        }
        if (!this.previewOriginals.containsKey(tunable)) {
            this.previewOriginals.put(tunable, tunable.read());
        }
        if (tunable.write(steps)) {
            com.g2806.radiante.client.pipeline.PipelineBuild.pushRuntimeChanges();
        }
    }

    /** Puts back what previewLive changed, for Undo. */
    void revertPreview() {
        boolean changed = false;
        for (var entry : this.previewOriginals.entrySet()) {
            if (entry.getValue() != null) {
                changed |= entry.getKey().write(entry.getValue());
            }
        }
        this.previewOriginals.clear();
        if (changed) {
            com.g2806.radiante.client.pipeline.PipelineBuild.pushRuntimeChanges();
        }
    }

    /** Reset to Defaults was pressed: the stored pipeline and shader pack settings go too, on apply. */
    boolean forgetStoredSettings;

    /** Advanced options changed and not applied yet, by AdvancedOptions.key; shared by the screens of one visit. */
    java.util.Map<String, String> pendingAdvanced = new java.util.HashMap<>();
    java.util.Map<String, com.g2806.radiante.client.option.EmissionColor> pendingBlockEmissions = new java.util.TreeMap<>(
        com.g2806.radiante.client.render.BlockEmissionControls.values());

    /**
     * Plain options (Options fields) changed on this screen, by field name, held until Apply or Done like every other
     * choice here. Written straight to Options they took effect while the screen was still open.
     */
    private final java.util.Map<String, Object> staged = new java.util.HashMap<>();

    /** Addon options changed on this screen, held until Apply or Done like the rest. */
    final java.util.Map<AddonImpl.SettingImpl<?>, Object> pendingAddons = new java.util.LinkedHashMap<>();

    @SuppressWarnings("unchecked")
    <T> T staged(String field, T current) {
        Object value = this.staged.get(field);
        return value != null ? (T) value : current;
    }

    void stage(String field, Object value) {
        this.staged.put(field, value);
    }

    /** Writes the staged plain options into Options. */
    private void applyStaged() {
        for (var entry : this.staged.entrySet()) {
            if (entry.getKey().equals("renderDistance")) {
                // Minecraft's own option, not one of ours.
                this.options.renderDistance().set((Integer) entry.getValue());
                continue;
            }
            try {
                Options.class.getField(entry.getKey()).set(null, entry.getValue());
            } catch (ReflectiveOperationException e) {
                com.g2806.radiante.client.RadianteClient.LOGGER.warn("Could not apply option {}", entry.getKey(), e);
            }
        }
        this.staged.clear();
    }

    final net.minecraft.client.Options options;

    SettingsChoices(Component title, net.minecraft.client.Options options) {
        super(title);
        this.options = options;
    }

    /** Carries every choice made so far over from the screen this one replaces. */
    void carryOver(SettingsChoices previous) {
        this.pendingFlux = previous.pendingFlux;
        this.pendingPreset = previous.pendingPreset;
        this.staged.putAll(previous.staged);
        this.pendingAddons.putAll(previous.pendingAddons);
        this.shownPreset = previous.shownPreset;
        this.pendingDlssMode = previous.pendingDlssMode;
        this.pendingRayReconstruction = previous.pendingRayReconstruction;
        this.pendingUpscalerMode = previous.pendingUpscalerMode;
        this.pendingRenderScale = previous.pendingRenderScale;
        this.pendingCustomScale = previous.pendingCustomScale;
        this.pendingAdvanced = previous.pendingAdvanced;
        this.pendingBlockEmissions = previous.pendingBlockEmissions;
        this.pendingGeneratedFrames = previous.pendingGeneratedFrames;
        this.pendingCloudMode = previous.pendingCloudMode;
        this.pendingChunkThreads = previous.pendingChunkThreads;
        this.pendingChunkBatchSize = previous.pendingChunkBatchSize;
        this.pendingChunkTotalBatches = previous.pendingChunkTotalBatches;
        this.pendingChunkAuto = previous.pendingChunkAuto;
        this.pendingCollectEmission = previous.pendingCollectEmission;
        this.pendingDebugLogging = previous.pendingDebugLogging;
        this.pendingBiomeAmbiance = previous.pendingBiomeAmbiance;
        this.pendingFirstPersonShadow = previous.pendingFirstPersonShadow;
        this.pendingEntityLightReach = previous.pendingEntityLightReach;
        this.pendingBiomeAmbianceStrength = previous.pendingBiomeAmbianceStrength;
        this.pendingVolumetricFog = previous.pendingVolumetricFog;
        this.pendingMotionBlur = previous.pendingMotionBlur;
        this.pendingCloudShadows = previous.pendingCloudShadows;
        this.pendingSeamlessScope = previous.pendingSeamlessScope;
        this.pendingRestir = previous.pendingRestir;
        this.pendingRestirGi = previous.pendingRestirGi;
        this.pendingFroxelFog = previous.pendingFroxelFog;
        this.pendingSeamlessGlass = previous.pendingSeamlessGlass;
        this.pendingPackToggles = new java.util.HashMap<>(previous.pendingPackToggles);
        this.pendingFrameGenerationBackend = previous.pendingFrameGenerationBackend;
        this.pendingBounces = previous.pendingBounces;
        this.pendingParallax = previous.pendingParallax;
        this.forgetStoredSettings = previous.forgetStoredSettings;
        this.pendingBedrockAtmosphere = previous.pendingBedrockAtmosphere;
        this.pendingFogSamples = previous.pendingFogSamples;
        this.pendingDepthOfField = previous.pendingDepthOfField;
        this.pendingReflexMode = previous.pendingReflexMode;
        this.pendingDebugLogging = previous.pendingDebugLogging;
        this.pendingDebugView = previous.pendingDebugView;
        this.pendingGpuTimings = previous.pendingGpuTimings;
        this.pendingTunables = previous.pendingTunables;
        this.pendingToneMethod = previous.pendingToneMethod;
        this.previewOriginals = previous.previewOriginals;
        this.autoTuneNotice = previous.autoTuneNotice;
    }

    /** While chunk building is automatic the pending values are the CPU's (Options.autoChunkBuilding). */
    void syncChunkAuto() {
        if (this.pendingChunkAuto) {
            int[] auto = Options.autoChunkBuilding();
            this.pendingChunkThreads = auto[0];
            this.pendingChunkBatchSize = auto[1];
            this.pendingChunkTotalBatches = auto[2];
        }
    }

    /**
     * DLSS is one vendor's upscaler and denoiser together; its quality modes and its frame generation belong to it
     * alone. Offering them next to FSR or XeSS suggests they can be combined, and they cannot.
     */
    boolean usingDlss() {
        return this.pendingPreset != null && this.pendingPreset.usesDlss();
    }

    /** Whether there are two ray tracers to choose from: a phone has Flux alone, an older GPU the path tracer alone. */
    static boolean offersTracer() {
        return !RadianteRenderer.isPhone() && Pipeline.fluxAvailable();
    }

    /** Whether Flux is the tracer chosen here, applied or not. */
    boolean fluxPicked() {
        if (this.pendingFlux == null) {
            this.pendingFlux = Pipeline.fluxChosen();
        }
        return this.pendingFlux;
    }

    /** Whether the shader pack in use can be drawn by Flux; one with no frame for it keeps the path tracer. */
    boolean fluxCanDraw() {
        if (this.fluxCanDraw == null) {
            this.fluxCanDraw = Pipeline.fluxDraws(true, PipelineShaderPack.shaderPackPath());
        }
        return this.fluxCanDraw;
    }

    /** Whether Flux draws as things are chosen here. */
    boolean flux() {
        return RadianteRenderer.isPhone() || fluxPicked() && fluxCanDraw();
    }

    /** Whether a setting of the shader pack does something with the tracer chosen here. */
    boolean counts(String attribute) {
        return !flux() || !FluxSettings.leavesOut(attribute);
    }

    /** What Ray Reconstruction starts as with the tracer chosen here (Pipeline.byDefault). */
    boolean rayReconstructionByDefault() {
        return Pipeline.byDefault(Presets.RT_DLSSRR, flux()) == Presets.RT_DLSSRR;
    }

    /** Whether the pipeline chosen here has Ray Reconstruction clean the picture. */
    boolean cleansWithRayReconstruction() {
        return appliedPreset() == Presets.RT_DLSSRR;
    }

    /** Chooses the tracer, and Flux at the quality level shown. */
    void pickTracer(boolean toFlux) {
        QualityPreset level = currentQuality();
        setTracer(toFlux);
        // Settings of Flux changed by hand stay; at their defaults they are just not at any level yet.
        if (flux() && level != QualityPreset.CUSTOM && fluxAsNew()) {
            applyFluxQuality(level);
        }
    }

    void setTracer(boolean toFlux) {
        this.pendingFlux = toFlux;
        // Ray Reconstruction stays as chosen, unless DLSS cannot run that way with this tracer.
        if (this.pendingRayReconstruction == null
            || !presetAvailable(this.pendingRayReconstruction ? Presets.RT_DLSSRR : Presets.RT_NRD_DLSS)) {
            this.pendingRayReconstruction = rayReconstructionByDefault();
        }
    }

    private boolean fluxAsNew() {
        return fluxSettings(defaultToggle(RtAttributes.FLUX_FULL_LIGHT_ATTRIBUTE, false),
            Tunable.FLUX_GATHER_RAYS.standardSteps(), Tunable.FLUX_CACHE_UPDATES.standardSteps(),
            defaultToggle(RtAttributes.FLUX_SHARP_REFLECTIONS_ATTRIBUTE, true));
    }

    /** Whether the settings of Flux are these; one the shader pack lacks agrees with anything. */
    private boolean fluxSettings(boolean fullLight, int gatherRays, int cacheUpdates, boolean sharpReflections) {
        Integer rays = this.pendingTunables == null ? null : this.pendingTunables.get(Tunable.FLUX_GATHER_RAYS);
        Integer updates = this.pendingTunables == null ? null : this.pendingTunables.get(Tunable.FLUX_CACHE_UPDATES);
        // Ray Reconstruction has every pixel's light whatever is chosen (PipelineBuild.valueForBuild).
        return (cleansWithRayReconstruction() || toggleIs(RtAttributes.FLUX_FULL_LIGHT_ATTRIBUTE, fullLight))
            && (rays == null || rays == gatherRays) && (updates == null || updates == cacheUpdates)
            && toggleIs(RtAttributes.FLUX_SHARP_REFLECTIONS_ATTRIBUTE, sharpReflections);
    }

    private boolean toggleIs(String attribute, boolean value) {
        return !PipelineSettings.supportsShaderPackToggle(attribute) || packToggleOn(attribute) == value;
    }

    private void applyFluxQuality(QualityPreset quality) {
        boolean phone = onPhone();
        setToggle(RtAttributes.FLUX_FULL_LIGHT_ATTRIBUTE, quality.fluxFullLight(phone));
        setToggle(RtAttributes.FLUX_SHARP_REFLECTIONS_ATTRIBUTE, quality.fluxSharpReflections(phone));
        if (this.pendingTunables != null) {
            this.pendingTunables.computeIfPresent(Tunable.FLUX_GATHER_RAYS, (k, v) -> quality.fluxGatherRays(phone));
            this.pendingTunables.computeIfPresent(Tunable.FLUX_CACHE_UPDATES, (k, v) -> quality.fluxCacheUpdates(phone));
        }
    }

    private void setToggle(String attribute, boolean value) {
        if (PipelineSettings.supportsShaderPackToggle(attribute)) {
            this.pendingPackToggles.put(attribute, value);
        }
    }

    /** A switch's default: the pack's, or a phone's own where it starts otherwise there. */
    private static boolean defaultToggle(String attribute, boolean standard) {
        String onAPhone = FluxSettings.phoneDefault(attribute);
        return onAPhone == null ? standard : onAPhone.equals("render_pipeline.true");
    }

    /** The clouds chosen here as the tracer chosen here draws them. */
    String chosenClouds() {
        return PipelineSettings.shownCloudMode(this.pendingCloudMode, flux());
    }

    /**
     * Whether a pipeline entry can be picked, with the tracer chosen here. The DLSS entry stands for DLSS with or without Ray Reconstruction, so it
     * is there too where the GPU runs DLSS super resolution alone (Apply then builds RT_NRD_DLSS).
     */
    boolean entryAvailable(Presets preset) {
        if (preset == Presets.RT_DLSSRR) {
            return presetAvailable(Presets.RT_DLSSRR) || presetAvailable(Presets.RT_NRD_DLSS);
        }
        return presetAvailable(preset);
    }

    boolean presetAvailable(Presets preset) {
        return Pipeline.isPresetAvailable(preset.key, flux());
    }

    /**
     * The pipeline Apply builds: the DLSS entry becomes RT_NRD_DLSS with Ray Reconstruction off, where NRD (or Flux
     * itself) is there to take over the denoising.
     */
    private Presets appliedPreset() {
        if (usingDlss()
            && (Boolean.FALSE.equals(this.pendingRayReconstruction) || !presetAvailable(Presets.RT_DLSSRR))
            && presetAvailable(Presets.RT_NRD_DLSS)) {
            return Presets.RT_NRD_DLSS;
        }
        return usingDlss() ? Presets.RT_DLSSRR : this.pendingPreset;
    }

    /** The FSR or XeSS modes when the chosen pipeline has one of those upscalers; null otherwise. */
    List<String> upscalerModes() {
        if (this.pendingPreset != null && this.pendingPreset.usesFsr()) {
            return PipelineSettings.FSR_MODES;
        }
        if (this.pendingPreset == Presets.RT_NRD_XESS) {
            return PipelineSettings.XESS_MODES;
        }
        return null;
    }

    String upscalerModule() {
        return this.pendingPreset != null && this.pendingPreset.usesFsr() ? PipelineSettings.FSR_MODULE_NAME : PipelineSettings.XESS_MODULE_NAME;
    }

    String upscalerAttribute() {
        return this.pendingPreset != null && this.pendingPreset.usesFsr() ? PipelineSettings.FSR_MODE_ATTRIBUTE : PipelineSettings.XESS_MODE_ATTRIBUTE;
    }

    /** The module and attribute holding the custom render resolution of the chosen pipeline's upscaler. */
    String[] renderScaleTarget() {
        if (usingDlss()) {
            return new String[] {Pipeline.DLSS_MODULE_NAME, PipelineSettings.DLSS_RENDER_SCALE_ATTRIBUTE};
        }
        if (this.pendingPreset != null && this.pendingPreset.usesFsr()) {
            return new String[] {PipelineSettings.FSR_MODULE_NAME, PipelineSettings.FSR_RENDER_SCALE_ATTRIBUTE};
        }
        if (this.pendingPreset == Presets.RT_NRD_XESS) {
            return new String[] {PipelineSettings.XESS_MODULE_NAME, PipelineSettings.XESS_RENDER_SCALE_ATTRIBUTE};
        }
        return null;
    }

    /**
     * Applies a pick in a mode list: true when it was Custom (the render resolution slider then shows), false when
     * it was a real mode, which also leaves Custom.
     */
    boolean chooseCustomMode(String value) {
        boolean custom = CUSTOM_MODE.equals(value);
        if (custom && !this.pendingCustomScale) {
            this.pendingRenderScale = Math.max(renderScaleMin(), Math.min(100,
                this.pendingRenderScale == null ? 50 : this.pendingRenderScale));
        }
        this.pendingCustomScale = custom;
        return custom;
    }

    /**
     * The lowest render resolution offered, in percent. DLSS copes with very low ones (its Ray Reconstruction has
     * its own floor in height); FSR and XeSS are designed for at most 3x, which is 33%, and fall apart below.
     */
    int renderScaleMin() {
        return usingDlss() ? 20 : 33;
    }

    /** Reads the render resolution stored in the pipeline once: a value above 0 means the Custom mode was in use. */
    void loadRenderScale() {
        String[] target = renderScaleTarget();
        if (target == null || this.pendingRenderScale != null) {
            return;
        }
        int stored = 0;
        String value = PipelineSettings.getModuleValue(target[0], target[1]);
        try {
            stored = value == null ? 0 : (int) Math.round(Double.parseDouble(value.trim()));
        } catch (NumberFormatException ignored) {
            // Left to the mode.
        }
        this.pendingCustomScale = stored > 0;
        this.pendingRenderScale = Math.max(renderScaleMin(), Math.min(100, stored > 0 ? stored : 50));
    }

    /** The FSR / XeSS mode a quality level uses: the same step as its DLSS mode. */
    private String upscalerModeFor(QualityPreset quality) {
        List<String> modes = upscalerModes();
        int mode = quality.upscalerStep(onPhone());
        return modes == null ? null : modes.get(Math.min(mode, modes.size() - 1));
    }

    private static boolean onPhone() {
        return RadianteRenderer.isPhone();
    }

    static final String WATER_SURFACE = "render_pipeline.module.ray_tracing.attribute.water_surface_mode";
    static final String WATER_REALISTIC = WATER_SURFACE + ".realistic";

    /** A pipeline attribute as the screen stands: changed in the Advanced settings and not applied yet, or applied. */
    String advancedValue(String module, String attribute) {
        String staged = this.pendingAdvanced.get(AdvancedOptions.key(module, attribute));
        return staged != null ? staged : PipelineSettings.getModuleValue(module, attribute);
    }

    /** Whether there is a realistic look to switch on: volumetric clouds and realistic water, with the tracer chosen here. */
    boolean offersRealisticLook() {
        return PipelineSettings.supportsClouds()
            && PipelineSettings.offeredCloudModes(flux()).contains(PipelineSettings.CLOUD_MODES.get(2))
            && advancedValue(Pipeline.RAY_TRACING_MODULE_NAME, WATER_SURFACE) != null;
    }

    /** Whether both are chosen, by the switch or one by one: it is no setting of its own, so it cannot disagree with them. */
    boolean realisticLook() {
        return offersRealisticLook() && PipelineSettings.CLOUD_MODES.get(2).equals(chosenClouds())
            && WATER_REALISTIC.equals(advancedValue(Pipeline.RAY_TRACING_MODULE_NAME, WATER_SURFACE));
    }

    void setRealisticLook(boolean on) {
        // Off, the clouds are those of the quality level again, which is asked for while the switch still stands.
        QualityPreset level = currentQuality();
        this.pendingCloudMode = PipelineSettings.CLOUD_MODES.get(on ? 2
            : level == QualityPreset.CUSTOM ? 1 : level.clouds(onPhone()));
        this.pendingAdvanced.put(AdvancedOptions.key(Pipeline.RAY_TRACING_MODULE_NAME, WATER_SURFACE), on ? WATER_REALISTIC
            : PipelineSettings.moduleDefaults(Pipeline.RAY_TRACING_MODULE_NAME)
                .getOrDefault(WATER_SURFACE, WATER_SURFACE + ".bedrock"));
    }

    /** The quality level the current choices match, or Custom. */
    QualityPreset currentQuality() {
        for (QualityPreset quality : QualityPreset.values()) {
            if (quality == QualityPreset.CUSTOM) {
                continue;
            }
            boolean dlssMatches = !this.pendingCustomScale && (!usingDlss() || Objects.equals(this.pendingDlssMode,
                PipelineSettings.DLSS_MODES.get(quality.dlssMode)));
            dlssMatches &= upscalerModes() == null || this.pendingUpscalerMode == null
                || Objects.equals(this.pendingUpscalerMode, upscalerModeFor(quality));
            boolean fogMatches = this.pendingVolumetricFog == null || this.pendingVolumetricFog == quality.fog(onPhone());
            boolean cloudsMatch = this.pendingCloudMode == null || realisticLook() || Objects.equals(chosenClouds(),
                PipelineSettings.shownCloudMode(PipelineSettings.CLOUD_MODES.get(quality.clouds(onPhone())), flux()));
            // What the tracer chosen does not read says nothing about the level. A phone's levels leave the fog alone.
            boolean shaderMatches = (this.pendingBounces == null || !counts(RtAttributes.RAY_BOUNCES_ATTRIBUTE)
                    || this.pendingBounces == quality.bounces)
                && (this.pendingParallax == null || !counts(RtAttributes.PARALLAX_ATTRIBUTE)
                    || this.pendingParallax == quality.parallax(onPhone()))
                && (this.pendingFogSamples == null || onPhone() || !counts(RtAttributes.VOLUMETRIC_SAMPLES_ATTRIBUTE)
                    || this.pendingFogSamples == quality.fogSamples);
            boolean fluxMatches = !flux() || fluxSettings(quality.fluxFullLight(onPhone()),
                quality.fluxGatherRays(onPhone()), quality.fluxCacheUpdates(onPhone()),
                quality.fluxSharpReflections(onPhone()));
            if (dlssMatches && fogMatches && cloudsMatch && shaderMatches && fluxMatches
                && staged("blockLightSampling", Options.blockLightSampling) == quality.blockLights
                && staged("renderDistance", this.options.renderDistance().get()) == quality.chunks(onPhone())) {
                return quality;
            }
        }
        return QualityPreset.CUSTOM;
    }

    void applyQuality(QualityPreset quality) {
        if (quality == QualityPreset.CUSTOM) {
            return;
        }
        if (usingDlss()) {
            this.pendingDlssMode = PipelineSettings.DLSS_MODES.get(quality.dlssMode);
        }
        if (upscalerModes() != null) {
            this.pendingUpscalerMode = upscalerModeFor(quality);
        }
        // A quality level picks the upscaler's mode; the Custom mode would hide that.
        this.pendingCustomScale = false;
        if (PipelineSettings.supportsVolumetricFog()) {
            this.pendingVolumetricFog = quality.fog(onPhone());
        }
        if (PipelineSettings.supportsClouds() && !realisticLook()) {
            this.pendingCloudMode = PipelineSettings.CLOUD_MODES.get(quality.clouds(onPhone()));
        }
        stage("blockLightSampling", quality.blockLights);
        stage("renderDistance", quality.chunks(onPhone()));
        if (this.pendingBounces != null) {
            this.pendingBounces = quality.bounces;
        }
        if (this.pendingParallax != null) {
            this.pendingParallax = quality.parallax(onPhone());
        }
        if (this.pendingFogSamples != null && !onPhone()) {
            this.pendingFogSamples = quality.fogSamples;
        }
        if (flux()) {
            applyFluxQuality(quality);
        }
    }

    /** Stages the choices recommended by {@link AutoTune} so the player can review, apply or undo them. */
    void applyAutoTune(AutoTune.Result result) {
        this.shownPreset = null;
        this.pendingPreset = result.preset() == Presets.RT_NRD_DLSS ? Presets.RT_DLSSRR : result.preset();
        // Measured with the tracer in use, which stays as chosen; one only picked so far has a start of its own.
        this.pendingRayReconstruction = flux() == Pipeline.usesFlux() ? result.rayReconstruction()
            : rayReconstructionByDefault();
        if (PipelineSettings.getShaderPackValue(RtAttributes.RAY_BOUNCES_ATTRIBUTE) != null) {
            this.pendingBounces = result.quality().bounces;
        }
        if (PipelineSettings.supportsShaderPackToggle(RtAttributes.PARALLAX_ATTRIBUTE)) {
            this.pendingParallax = result.quality().parallax;
        }
        if (PipelineSettings.getShaderPackValue(RtAttributes.VOLUMETRIC_SAMPLES_ATTRIBUTE) != null) {
            this.pendingFogSamples = result.quality().fogSamples;
        }
        applyQuality(result.quality());
        stage("renderDistance", result.renderDistance());
        stage("tracedTextureDetail", result.tracedTextureDetail());
        stage("outputResolution", OutputResolution.DEFAULT.name());
        this.pendingCollectEmission = true;
        this.pendingChunkAuto = true;
        syncChunkAuto();
        // On without Boost: a ray traced frame waits on the GPU, so higher clocks would gain little for their power.
        this.pendingReflexMode = result.reflex() ? Options.REFLEX_ON : Options.REFLEX_OFF;
        if (PipelineSettings.supportsShaderPackToggle(RtAttributes.FROXEL_FOG_ATTRIBUTE)) {
            this.pendingFroxelFog = Boolean.TRUE;
        }
        if (PipelineSettings.supportsShaderPackToggle(RtAttributes.CACHE_DEEP_BOUNCES_ATTRIBUTE)) {
            this.pendingPackToggles.put(RtAttributes.CACHE_DEEP_BOUNCES_ATTRIBUTE, Boolean.TRUE);
        }
        Component presetLabel = Component.translatable(result.preset().key);
        Component qualityLabel = Component.translatable(result.quality().key);
        if (result.liveMeasured()) {
            this.autoTuneNotice = Component.translatable("options.radiante.optimize_gpu.done_live",
                presetLabel, qualityLabel, String.format(java.util.Locale.ROOT, "%.1f", result.measuredGpuMs()),
                String.format(java.util.Locale.ROOT, "%.1f", result.effectiveVramMb() / 1024.0));
        } else {
            this.autoTuneNotice = Component.translatable("options.radiante.optimize_gpu.done_estimate",
                presetLabel, qualityLabel,
                String.format(java.util.Locale.ROOT, "%.1f", result.effectiveVramMb() / 1024.0));
        }
    }

    /** Every setting on this screen back to how a fresh install has it. */
    void resetToDefaults() {
        // Staged like every other change: Reset to Defaults then Undo leaves the options as they were.
        stage("blockLightSampling", true);
        stage("heldItemLight", true);
        stage("rainWetness", true);
        stage("snowAccumulation", true);
        stage("blockOutline", false);
        stage("phoneStaysCool", true);
        stage("touchMenu", com.g2806.radiante.client.AndroidSupport.isAndroid());
        stage("modOverlays", true);
        stage("textBackgrounds", true);
        stage("glowingPixelLight", false);
        stage("unlitBlockLight", true);
        stage("hdrPeakNits", 1000);
        stage("hdrPaperWhiteNits", 200);
        stage("parallaxTransparentEdges", false);
        stage("dayBrightness", 25);
        stage("nightBrightness", 35);
        stage("emissionBrightness", 12);
        stage("heldLightBrightness", 12);
        stage("volumetricFogStrength", Options.DEFAULT_FOG_STRENGTH);
        stage("starAltitude", 100);
        stage("cloudHeightOffset", 0);
        stage("sunPathTilt", 0);
        stage("sunPathAzimuth", 0);
        stage("sunSpriteRotation", 0);
        stage("moonFollowsSun", true);
        stage("moonPathTilt", 0);
        stage("moonPathAzimuth", 0);
        stage("moonSpriteRotation", 0);
        stage("vanillaCelestialOrientation", true);
        stage("outputResolution", OutputResolution.DEFAULT.name());
        stage("outputResolutionPercent", OutputResolution.DEFAULT_PERCENT);
        this.forgetStoredSettings = true;
        this.pendingFlux = offersTracer();
        // DLSS where the GPU has it, otherwise FSR, which every GPU runs: never back to no upscaler at all.
        this.pendingPreset = entryAvailable(Presets.RT_DLSSRR) ? Presets.RT_DLSSRR
            : presetAvailable(Presets.RT_NRD_FSR) ? Presets.RT_NRD_FSR
            : presetAvailable(Presets.RT_GSR) ? Presets.RT_GSR : null;
        this.pendingDlssMode = "render_pipeline.module.dlss.attribute.mode.ultra_performance";
        this.pendingRayReconstruction = rayReconstructionByDefault();
        this.pendingGeneratedFrames = 0;
        this.pendingCloudMode = PipelineSettings.supportsClouds() ? PipelineSettings.CLOUD_MODES.get(1) : null;
        this.pendingChunkAuto = true;
        syncChunkAuto();
        this.pendingCollectEmission = true;
        this.pendingDebugLogging = true;
        this.pendingBiomeAmbiance = false;
        this.pendingFirstPersonShadow = true;
        this.pendingEntityLightReach = 64;
        this.pendingFrameGenerationBackend = 0;
        this.pendingBiomeAmbianceStrength = 100;
        this.pendingVolumetricFog = PipelineSettings.supportsVolumetricFog() ? Boolean.TRUE : null;
        this.pendingMotionBlur = Boolean.FALSE;
        this.pendingCloudShadows = Boolean.FALSE;
        // radiante-pt's default (configs.json). Off: the plain sampler's four lights a pixel are quicker and keep the
        // shadows of a room with several lights sharp, which the reuse softens.
        this.pendingRestir = Boolean.FALSE;
        this.pendingRestirGi = PipelineSettings.supportsShaderPackToggle(RtAttributes.RESTIR_GI_ATTRIBUTE)
            ? RESTIR_GI_DEFAULT : null;
        this.pendingFroxelFog = PipelineSettings.supportsShaderPackToggle(RtAttributes.FROXEL_FOG_ATTRIBUTE)
            ? Boolean.TRUE : null;
        this.pendingSeamlessGlass =
            PipelineSettings.supportsShaderPackToggle(RtAttributes.SEAMLESS_GLASS_ATTRIBUTE) ? Boolean.FALSE : null;
        // Not carried over the pack's defaults (applyChanges): the pack's own default stands.
        this.pendingSeamlessScope = null;
        this.pendingPackToggles.clear();
        for (String attribute : List.of(RtAttributes.CACHE_DEEP_BOUNCES_ATTRIBUTE,
            RtAttributes.BEDROCK_MATERIALS_ATTRIBUTE, RtAttributes.ADAPTIVE_LIGHT_GRID_ATTRIBUTE)) {
            if (PipelineSettings.supportsShaderPackToggle(attribute)) {
                this.pendingPackToggles.put(attribute, Boolean.TRUE);
            }
        }
        if (PipelineSettings.supportsShaderPackToggle(RtAttributes.WIND_ATTRIBUTE)) {
            this.pendingPackToggles.put(RtAttributes.WIND_ATTRIBUTE, Boolean.FALSE);
        }
        setToggle(RtAttributes.FLUX_FULL_LIGHT_ATTRIBUTE, defaultToggle(RtAttributes.FLUX_FULL_LIGHT_ATTRIBUTE, false));
        setToggle(RtAttributes.FLUX_SHARP_REFLECTIONS_ATTRIBUTE,
            defaultToggle(RtAttributes.FLUX_SHARP_REFLECTIONS_ATTRIBUTE, true));
        // Auto Focus back on too: cleared with the other toggles above, the row could hand its old value back.
        if (PipelineSettings.supportsShaderPackToggle(RtAttributes.DOF_AUTO_FOCUS_ATTRIBUTE)) {
            this.pendingPackToggles.put(RtAttributes.DOF_AUTO_FOCUS_ATTRIBUTE, Boolean.TRUE);
        }
        this.pendingDepthOfField = Boolean.FALSE;
        this.pendingReflexMode = Options.REFLEX_OFF;
        // The shader pack's own defaults.
        this.pendingBounces = this.pendingBounces == null ? null : 4;
        this.pendingParallax = this.pendingParallax == null ? null
            : Boolean.valueOf(defaultToggle(RtAttributes.PARALLAX_ATTRIBUTE, true));
        this.pendingBedrockAtmosphere = this.pendingBedrockAtmosphere == null ? null : Boolean.TRUE;
        this.pendingFogSamples = this.pendingFogSamples == null ? null : 16;
        this.pendingUpscalerMode = upscalerModes() == null ? null : upscalerModes().get(0);
        this.pendingCustomScale = false;
        this.pendingRenderScale = null;
        this.pendingAdvanced.clear();
        this.pendingBlockEmissions.clear();
        for (AddonImpl addon : AddonRegistry.addons()) {
            for (AddonImpl.SettingImpl<?> setting : addon.settings()) {
                this.pendingAddons.put(setting, setting.defaultValue());
            }
        }
        if (this.pendingTunables != null) {
            this.pendingTunables.replaceAll((tunable, value) -> tunable.standardSteps());
        }
        if (this.pendingToneMethod != null) {
            this.pendingToneMethod = PictureStyle.ToneMethod.BEDROCK;
        }
    }

    void readTunables() {
        if (this.pendingTunables != null) {
            return;
        }
        this.pendingTunables = new java.util.EnumMap<>(Tunable.class);
        for (Tunable tunable : Tunable.ALL) {
            Integer value = tunable.read();
            if (value != null) {
                this.pendingTunables.put(tunable, value);
            }
        }
        this.pendingToneMethod = PictureStyle.ToneMethod.of(PipelineSettings.getModuleValue(Pipeline.TONE_MAPPING_MODULE_NAME,
            "render_pipeline.module.tone_mapping.attribute.method"));
    }

    PictureStyle currentStyle() {
        for (PictureStyle style : PictureStyle.values()) {
            if (style.matches(this.pendingToneMethod, this.pendingTunables)) {
                return style;
            }
        }
        return PictureStyle.CUSTOM;
    }

    /** Bedrock's fog volume is what fogs the air, as things are chosen here. */
    boolean bedrockFog() {
        return packToggleOn("render_pipeline.module.ray_tracing.attribute.bedrock_volumetric_fog");
    }

    boolean packToggleOn(String attribute) {
        Boolean pending = this.pendingPackToggles.get(attribute);
        return pending != null ? pending
            : PipelineSettings.supportsShaderPackToggle(attribute) && PipelineSettings.isShaderPackToggleOn(attribute);
    }

    /**
     * Applies what was changed; true when the pipeline has to be rebuilt (left to the caller, see applyAndOpen).
     * Changed values the shader pack reads live are handed to the renderer here instead.
     */
    boolean applyChanges() {
        if (this.applied) {
            return false;
        }
        this.applied = true;
        // What the player applies in safe mode is kept: it is how a setting that crashes the GPU gets changed.
        com.g2806.radiante.client.render.GpuCrashGuard.leaveSafeMode();
        applyStaged();
        com.g2806.radiante.client.render.BlockEmissionControls.apply(this.pendingBlockEmissions);
        if (!this.pendingAddons.isEmpty()) {
            try {
                AddonRegistry.apply(this.pendingAddons);
            } catch (RuntimeException e) {
                RadianteClient.LOGGER.warn("Could not apply the addons' settings", e);
            }
            this.pendingAddons.clear();
        }
        Options.chunkBuildingAuto = this.pendingChunkAuto;
        syncChunkAuto();

        if (this.pendingChunkThreads != Options.chunkBuildingThreads) {
            Options.setChunkBuildingThreads(this.pendingChunkThreads, false);
        }
        if (this.pendingChunkBatchSize != Options.chunkBuildingBatchSize) {
            Options.setChunkBuildingBatchSize(this.pendingChunkBatchSize, false);
        }
        if (this.pendingChunkTotalBatches != Options.chunkBuildingTotalBatches) {
            Options.setChunkBuildingTotalBatches(this.pendingChunkTotalBatches, false);
        }
        if (this.pendingCollectEmission != Options.collectChunkEmission) {
            Options.setCollectChunkEmission(this.pendingCollectEmission, false);
        }
        Options.biomeAmbiance = this.pendingBiomeAmbiance;
        Options.firstPersonShadow = this.pendingFirstPersonShadow;
        if (this.pendingEntityLightReach != Options.entityLightReach) {
            Options.setEntityLightReach(this.pendingEntityLightReach, false);
        }
        if (this.pendingReflexMode != Options.reflexMode) {
            Options.reflexMode = this.pendingReflexMode;
            FrameGeneration.applyReflex();
        }
        Options.biomeAmbianceStrength = this.pendingBiomeAmbianceStrength;
        if (this.pendingDebugLogging != Options.debugLogging) {
            Options.setDebugLogging(this.pendingDebugLogging, false);
        }
        if (this.pendingGpuTimings != null) {
            RadianteDebugEntries.setGpuTimingsShown(this.pendingGpuTimings);
        }
        if (FrameGeneration.maxGeneratedFrames() <= 0) {
            this.pendingGeneratedFrames = 0;
        }
        Options.frameGenerationBackend = this.pendingFrameGenerationBackend;
        FrameGeneration.applyBackend();
        this.pendingGeneratedFrames = Math.min(this.pendingGeneratedFrames, FrameGeneration.maxGeneratedFrames());
        boolean wantsFrameGeneration = this.pendingGeneratedFrames > 0;
        if (wantsFrameGeneration != Options.frameGeneration || this.pendingGeneratedFrames != Options.generatedFrames) {
            Options.frameGeneration = wantsFrameGeneration;
            Options.generatedFrames = Math.max(1, this.pendingGeneratedFrames);
            FrameGeneration.setGeneratedFrames(this.pendingGeneratedFrames);
        }
        Options.overwriteConfig();

        // Whether a pipeline setting was written (then it is saved), and whether one needs the pipeline built anew;
        // the values the shader pack reads live do not, they go to the renderer at the end.
        boolean changed = false;
        boolean structural = false;
        if (this.forgetStoredSettings) {
            // Every shader pack setting back to the pack's defaults, those without a place on this screen included;
            // the ones on it are applied over them below.
            Pipeline.resetToDefaults();
            changed = true;
            structural = true;
        }
        Presets appliedPreset = appliedPreset();
        if (this.pendingFlux != null && this.pendingFlux != Pipeline.fluxChosen()) {
            // What the preset is made of hangs on the tracer, so it is put together anew even when it is the same one.
            Pipeline.switchTracer(this.pendingFlux, appliedPreset != null ? appliedPreset.key
                : Pipeline.INSTANCE.getActivePresetName());
            changed = true;
            structural = true;
        } else if (appliedPreset != null
            && !Objects.equals(appliedPreset.key, Pipeline.INSTANCE.getActivePresetName())) {
            if (Options.debugLogging) {
                RadianteClient.LOGGER.info("[settings] preset: {} -> {}", Pipeline.INSTANCE.getActivePresetName(),
                    appliedPreset.key);
            }
            Pipeline.switchToPresetMode(appliedPreset.key);
            changed = true;
            structural = true;
        }
        if (this.pendingVolumetricFog != null) {
            changed |= PipelineSettings.setVolumetricFog(this.pendingVolumetricFog);
        }
        if (this.pendingBounces != null) {
            changed |= PipelineSettings.setShaderPackValue(RtAttributes.RAY_BOUNCES_ATTRIBUTE,
                String.valueOf(this.pendingBounces));
        }
        if (this.pendingBedrockAtmosphere != null) {
            changed |= PipelineSettings.setShaderPackToggle(RtAttributes.BEDROCK_ATMOSPHERE_ATTRIBUTE,
                this.pendingBedrockAtmosphere);
        }
        if (this.pendingParallax != null) {
            changed |= PipelineSettings.setShaderPackToggle(RtAttributes.PARALLAX_ATTRIBUTE, this.pendingParallax);
        }
        if (this.pendingFogSamples != null) {
            changed |= PipelineSettings.setShaderPackValue(RtAttributes.VOLUMETRIC_SAMPLES_ATTRIBUTE,
                String.valueOf(this.pendingFogSamples));
        }
        if (this.pendingTunables != null) {
            for (java.util.Map.Entry<Tunable, Integer> entry : this.pendingTunables.entrySet()) {
                changed |= entry.getKey().write(entry.getValue());
            }
        }
        if (this.pendingToneMethod != null) {
            changed |= PipelineSettings.setModuleValue(Pipeline.TONE_MAPPING_MODULE_NAME,
                "render_pipeline.module.tone_mapping.attribute.method", this.pendingToneMethod.value);
        }
        if (this.pendingMotionBlur != null) {
            changed |= PipelineSettings.setShaderPackToggle(RtAttributes.MOTION_BLUR_ATTRIBUTE, this.pendingMotionBlur);
        }
        if (this.pendingFroxelFog != null) {
            changed |= PipelineSettings.setShaderPackToggle(RtAttributes.FROXEL_FOG_ATTRIBUTE, this.pendingFroxelFog);
        }
        for (java.util.Map.Entry<String, Boolean> toggle : this.pendingPackToggles.entrySet()) {
            changed |= PipelineSettings.setShaderPackToggle(toggle.getKey(), toggle.getValue());
        }
        if (this.pendingSeamlessGlass != null) {
            changed |= PipelineSettings.setShaderPackToggle(RtAttributes.SEAMLESS_GLASS_ATTRIBUTE, this.pendingSeamlessGlass);
        }
        if (this.pendingRestir != null) {
            changed |= PipelineSettings.setShaderPackToggle(RtAttributes.RESTIR_ATTRIBUTE, this.pendingRestir);
        }
        if (this.pendingRestirGi != null) {
            changed |= PipelineSettings.setShaderPackToggle(RtAttributes.RESTIR_GI_ATTRIBUTE, this.pendingRestirGi);
        }
        if (this.pendingSeamlessScope != null) {
            changed |= PipelineSettings.setShaderPackValue(SEAMLESS_SCOPE, this.pendingSeamlessScope);
        }
        if (this.pendingCloudShadows != null) {
            changed |= PipelineSettings.setShaderPackToggle(RtAttributes.CLOUD_SHADOWS_ATTRIBUTE, this.pendingCloudShadows);
        }
        if (this.pendingDepthOfField != null) {
            changed |= PipelineSettings.setShaderPackToggle(RtAttributes.DEPTH_OF_FIELD_ATTRIBUTE, this.pendingDepthOfField);
        }
        // Compared as they are drawn: clouds stored for the path tracer are kept while Flux shows others in their place.
        if (this.pendingCloudMode != null && !Objects.equals(chosenClouds(), PipelineSettings.getCloudMode())) {
            changed |= PipelineSettings.setCloudMode(chosenClouds());
        }
        // The mode lives on the DLSS module, which only exists once the DLSS pipeline is assembled.
        if (this.pendingDlssMode != null) {
            changed |= PipelineSettings.setDlssMode(this.pendingDlssMode);
        }
        if (this.pendingUpscalerMode != null && upscalerModes() != null) {
            changed |= PipelineSettings.setModuleValue(upscalerModule(), upscalerAttribute(), this.pendingUpscalerMode);
        }
        if (this.pendingDebugView != null) {
            changed |= Pipeline.setDebugView(this.pendingDebugView);
        }
        for (java.util.Map.Entry<String, String> advanced : this.pendingAdvanced.entrySet()) {
            String[] target = advanced.getKey().split("\n", 2);
            changed |= PipelineSettings.setModuleValue(target[0], target[1], advanced.getValue());
        }
        this.pendingAdvanced.clear();
        String[] renderScale = renderScaleTarget();
        if (this.pendingRenderScale != null && renderScale != null) {
            changed |= PipelineSettings.setModuleValue(renderScale[0], renderScale[1],
                this.pendingCustomScale ? this.pendingRenderScale + ".0" : "0.0");
        }
        if (changed) {
            Pipeline.savePipeline();
        }
        if (!changed) {
            return false;
        }
        // Only what is compiled into the pipeline waits for a build; the rest reaches the renderer now, or is built
        // after all when the renderer turns it down. Saved after the push, as a build would have saved it.
        boolean rebuild = structural || PipelineBuild.takeStructuralChange() || !PipelineBuild.pushRuntimeChanges();
        if (!rebuild) {
            Pipeline.savePipeline();
        }
        return rebuild;
    }
}
