package com.g2806.radiante.client.pipeline;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.pipeline.config.AttributeConfig;
import com.g2806.radiante.client.pipeline.config.ImageConfig;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import static com.g2806.radiante.client.pipeline.PipelineSettings.*;
import static com.g2806.radiante.client.pipeline.PipelineBuild.*;
import static com.g2806.radiante.client.pipeline.PipelineShaderPack.*;

/**
 * The render pipeline: the modules in use, how their images connect and the values of their attributes, with the
 * settings' way to read and change those values and the build that hands it all to the renderer. Its parts live
 * beside it: which modules a preset is made of in {@link PresetAssembly}, the files it is stored in in
 * {@link PipelineStore}, a module's attributes as the shader pack declares them in {@link ModuleAttributes}, the
 * layout the renderer reads in {@link NativePipelineParams}, and the attribute names in {@link RtAttributes}. The
 * native methods and the classes {@code pipeline.yaml} is made of stay here, where the renderer and the file look
 * for them by name.
 */
public class Pipeline {

    public static Pipeline INSTANCE = new Pipeline();

    /**
     * What assembling a pipeline asks of the game and of the native renderer: which modules this build of the
     * renderer has, what a module says about its attributes, whether DLSS can do Ray Reconstruction, and the
     * language the attributes' names come in. In the game that is the renderer itself; a test puts its own answers
     * here, so the presets and the stored pipeline can be checked without a game or a GPU.
     */
    interface Host {

        boolean hasModule(String name);

        String attributes(String name, String[] attributes, String language);

        boolean rayReconstruction();

        boolean dlssSuperResolution();

        /** Whether this is a phone, or a PC that plays one: the renderer then has Radiante Flux and no other tracer. */
        boolean phone();

        /** Whether the GPU can run Radiante Flux. */
        boolean flux();

        /** Whether a shader pack, by its stored path, has a frame for Radiante Flux. */
        boolean packHasFlux(String pack);

        String language();
    }

    static final Host RENDERER = new Host() {
        @Override
        public boolean hasModule(String name) {
            return isNativeModuleAvailable(name)
                && !com.g2806.radiante.client.download.UpscalerDownloads.isModuleRemoved(name);
        }

        @Override
        public String attributes(String name, String[] attributes, String language) {
            return getAttributes(name, attributes, language);
        }

        @Override
        public boolean rayReconstruction() {
            return isRayReconstructionAvailable();
        }

        @Override
        public boolean dlssSuperResolution() {
            return isDlssSuperResolutionAvailable();
        }

        @Override
        public boolean phone() {
            return com.g2806.radiante.client.render.RadianteRenderer.isPhone();
        }

        @Override
        public boolean flux() {
            return isFluxAvailable();
        }

        @Override
        public boolean packHasFlux(String pack) {
            return ShaderPackLibrary.hasFluxFrame(pack);
        }

        @Override
        public String language() {
            return ModuleAttributes.getCurrentLanguageCode();
        }
    };

    static Host host = RENDERER;
    public static final String RAY_TRACING_MODULE_NAME = "render_pipeline.module.ray_tracing.name";
    static final String RAY_TRACING_SHADER_PACK_PATH_ATTRIBUTE = "render_pipeline.module.ray_tracing.attribute.shader_pack_path";
    static final String BUILT_IN_SHADER_PACK_PATH = "shaders/world/ray_tracing/radiante-pt.zip";
    static final String SHADER_PACK_CONFIG_FILE = "configs.json";
    public static final String DLSS_MODULE_NAME = "render_pipeline.module.dlss.name";
    static final String NRD_MODULE_NAME = "render_pipeline.module.nrd.name";
    static final String TEMPORAL_ACCUMULATION_MODULE_NAME = "render_pipeline.module.temporal_accumulation.name";
    public static final String TONE_MAPPING_MODULE_NAME = "render_pipeline.module.tone_mapping.name";
    public static final String POST_RENDER_MODULE_NAME = "render_pipeline.module.post_render.name";
    static Path PIPELINE_CONFIG_PATH = null;
    final List<Module> modules = new ArrayList<>();
    final Map<ImageConfig, List<ImageConfig>> moduleConnections = new HashMap<>();
    private Map<String, ModuleEntry> moduleEntries;

    PipelineMode mode = PipelineMode.PRESET;
    String activePresetName = null;
    /**
     * Whether the modules are put together for Radiante Flux. The choice itself is an attribute of the ray tracing
     * module (TRACER_ATTRIBUTE), but what a preset is made of hangs on it, and it is put together before its modules
     * have their stored values. {@link #followTracer()} keeps the two in step.
     */
    private volatile boolean flux;
    /**
     * Runtime attributes changed since the last build, by name, for pushRuntimeChanges to hand to the renderer.
     * Names rather than the attributes themselves: every build replaces the attribute lists.
     */
    final Map<String, String> pendingRuntimeChanges = new LinkedHashMap<>();
    /** Something changed since the last build that only a build applies (see takeStructuralChange). */
    boolean structuralChange;

    private Pipeline() {
    }

    public static void initFolderPath(Path folderPath) {
        PIPELINE_CONFIG_PATH = folderPath.resolve("pipeline.yaml");
        PipelineStore.migrateRenamedPack(folderPath);
        PipelineStore.migrateBuiltInPixelLight();
        ShaderPackLibrary.recoverFromCrashedTrial(folderPath, PIPELINE_CONFIG_PATH);
    }

    public static void reloadAllModuleEntries() {
        try {
            INSTANCE.moduleEntries = ModuleEntry.loadAllModuleEntries();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static void clear() {
        INSTANCE.modules.clear();
        INSTANCE.moduleConnections.clear();
    }

    public static Module addModule(String name) {
        if (!isModuleAvailable(name)) {
            throw new RuntimeException("Module with name " + name + " is not available.");
        }

        ModuleEntry moduleEntry = INSTANCE.moduleEntries.get(name);
        if (moduleEntry == null) {
            throw new RuntimeException("Module with name " + name + " not found.");
        }

        Module module = moduleEntry.loadModule();
        if (module == null) {
            throw new RuntimeException("Module with name " + name + " not found.");
        }
        ModuleAttributes.getModuleAttributes(module);
        INSTANCE.modules.add(module);

        return module;
    }

    public static boolean isModuleAvailable(String moduleName) {
        if (moduleName == null || moduleName.isEmpty()) {
            return false;
        }
        if (INSTANCE.moduleEntries == null || !INSTANCE.moduleEntries.containsKey(moduleName)) {
            return false;
        }
        return host.hasModule(moduleName);
    }

    static boolean areModulesAvailable(String... moduleNames) {
        if (moduleNames == null || moduleNames.length == 0) {
            return false;
        }
        for (String moduleName : moduleNames) {
            if (!isModuleAvailable(moduleName)) {
                return false;
            }
        }
        return true;
    }

    static final String FLUX = "flux";
    static final String PATH_TRACER = "pt";

    /** Whether the renderer can draw with Radiante Flux here. On a phone it draws with nothing else. */
    public static boolean fluxAvailable() {
        if (host.phone()) {
            return true;
        }
        try {
            return host.flux();
        } catch (UnsatisfiedLinkError olderRenderer) {
            return false;
        }
    }

    /** Whether Radiante Flux draws the pipeline as it is put together now. */
    public static boolean usesFlux() {
        return INSTANCE.flux || host.phone();
    }

    /** Whether Flux is the tracer chosen, although it may not draw: see {@link #fluxDraws}. */
    public static boolean fluxChosen() {
        AttributeConfig tracer = findAttribute(getRayTracingModule(), RtAttributes.TRACER_ATTRIBUTE);
        return tracer != null && FLUX.equals(tracer.value);
    }

    /**
     * Whether Flux draws with this choice and this shader pack: chosen, on a GPU that can, with a pack that has a frame
     * for it. The renderer decides the same way, and draws with the path tracer otherwise.
     */
    public static boolean fluxDraws(boolean chosen, String pack) {
        return host.phone() || chosen && fluxAvailable() && host.packHasFlux(pack);
    }

    /**
     * Chooses the tracer and puts the preset together for it, keeping the settings as {@link #switchToPresetMode} does:
     * Flux cleans its own light, so its pipelines have no NRD. The caller builds it.
     */
    public static void switchTracer(boolean toFlux, String presetName) {
        setModuleValue(RAY_TRACING_MODULE_NAME, RtAttributes.TRACER_ATTRIBUTE, toFlux ? FLUX : PATH_TRACER);
        INSTANCE.flux = fluxDraws(toFlux, shaderPackPath());
        switchToPresetMode(presetName);
    }

    /**
     * Puts the preset together anew when it is not the one for the tracer that is going to draw: the tracer came with a
     * settings code, or another shader pack was chosen that has no frame for Flux. Every module keeps the values it
     * has, the ones not saved yet too. A pipeline of the player's own is left as it is.
     */
    static void followTracer() {
        boolean draws = fluxDraws(fluxChosen(), shaderPackPath());
        if (draws == usesFlux()) {
            return;
        }
        INSTANCE.flux = draws;
        Presets active = Presets.byKey(INSTANCE.activePresetName);
        if (INSTANCE.mode != PipelineMode.PRESET || active == null) {
            return;
        }
        List<Module> before = new ArrayList<>(INSTANCE.modules);
        // Ray Reconstruction stays as it was: trying a pack Flux cannot draw, and going back, turned it off.
        assemblePreset(isPresetAvailable(active.key, draws) ? active.key : byDefault(active, draws).key);
        for (Module module : INSTANCE.modules) {
            for (Module old : before) {
                if (Objects.equals(module.name, old.name)) {
                    module.takeSettingsOf(old);
                }
            }
        }
        normaliseRayReconstruction();
        RadianteClient.LOGGER.info("The world is drawn by {} now: {}", draws ? "Radiante Flux" : "Radiante PT",
            INSTANCE.activePresetName);
    }

    /**
     * The preset that stands for an upscaler before anyone chose about Ray Reconstruction: with it wherever it runs, for
     * either tracer. Flux can clean its own light, but reflections and the shade in corners are finer with it.
     */
    public static Presets byDefault(Presets preset, boolean withFlux) {
        if (!preset.usesDlss()) {
            return preset;
        }
        return isPresetAvailable(Presets.RT_NRD_DLSS.key, withFlux) && !isPresetAvailable(Presets.RT_DLSSRR.key, withFlux)
            ? Presets.RT_NRD_DLSS : Presets.RT_DLSSRR;
    }

    public static boolean isPresetAvailable(String presetName) {
        return isPresetAvailable(presetName, usesFlux());
    }

    /** Whether a preset can run here with that tracer. Those of Flux are the same without NRD: it cleans its own light. */
    public static boolean isPresetAvailable(String presetName, boolean withFlux) {
        // Where there is nothing but ray queries the renderer has no DLSS, XeSS or NRD either.
        if (host.phone() != Objects.equals(presetName, Presets.RT_GSR.key)) {
            return false;
        }
        if (withFlux && !host.phone()) {
            Presets preset = Presets.byKey(presetName);
            String upscaler = preset == null ? null : PresetAssembly.upscalerOf(preset);
            return preset != null
                    && areModulesAvailable(RAY_TRACING_MODULE_NAME, TONE_MAPPING_MODULE_NAME, POST_RENDER_MODULE_NAME)
                    && (upscaler == null || isModuleAvailable(upscaler))
                    && (preset != Presets.RT_DLSSRR || rayReconstructionAvailable())
                    && (preset != Presets.RT_NRD_DLSS || host.dlssSuperResolution());
        }
        if (Objects.equals(presetName, Presets.RT_GSR.key)) {
            return areModulesAvailable(
                    RAY_TRACING_MODULE_NAME,
                    FSR_MODULE_NAME,
                    TONE_MAPPING_MODULE_NAME,
                    POST_RENDER_MODULE_NAME);
        }

        if (Objects.equals(presetName, Presets.RT_DLSSRR.key)) {
            return areModulesAvailable(
                    RAY_TRACING_MODULE_NAME,
                    DLSS_MODULE_NAME,
                    TONE_MAPPING_MODULE_NAME,
                    POST_RENDER_MODULE_NAME)
                    && rayReconstructionAvailable();
        }

        if (Objects.equals(presetName, Presets.RT_NRD.key)) {
            return areModulesAvailable(
                    RAY_TRACING_MODULE_NAME,
                    NRD_MODULE_NAME,
                    TEMPORAL_ACCUMULATION_MODULE_NAME,
                    TONE_MAPPING_MODULE_NAME,
                    POST_RENDER_MODULE_NAME);
        }

        if (Objects.equals(presetName, Presets.RT_NRD_FSR.key)) {
            return areModulesAvailable(
                    RAY_TRACING_MODULE_NAME,
                    NRD_MODULE_NAME,
                    FSR_MODULE_NAME,
                    TONE_MAPPING_MODULE_NAME,
                    POST_RENDER_MODULE_NAME);
        }

        if (Objects.equals(presetName, Presets.RT_NRD_XESS.key)) {
            return areModulesAvailable(
                    RAY_TRACING_MODULE_NAME,
                    NRD_MODULE_NAME,
                    XESS_MODULE_NAME,
                    TONE_MAPPING_MODULE_NAME,
                    POST_RENDER_MODULE_NAME);
        }

        if (Objects.equals(presetName, Presets.RT_NRD_DLSS.key)) {
            return areModulesAvailable(
                    RAY_TRACING_MODULE_NAME,
                    NRD_MODULE_NAME,
                    DLSS_MODULE_NAME,
                    TONE_MAPPING_MODULE_NAME,
                    POST_RENDER_MODULE_NAME)
                    && host.dlssSuperResolution();
        }

        return false;
    }

    /**
     * Whether DLSS can run Ray Reconstruction on this GPU. NGX may offer super resolution alone (an old driver, a GPU it
     * does not support Ray Reconstruction on), and the Ray Reconstruction pipeline then drew nothing at all.
     */
    static boolean rayReconstructionAvailable() {
        try {
            return host.rayReconstruction();
        } catch (UnsatisfiedLinkError olderRenderer) {
            // A renderer from before the question: DLSS meant Ray Reconstruction then.
            return true;
        }
    }

    /** Whether the GPU can run Radiante Flux: ray queries, and as many descriptor sets at once as its passes bind. */
    public static native boolean isFluxAvailable();

    /** Whether DLSS Ray Reconstruction denoises the picture now, in place of NRD or a shader pack's own denoiser. */
    public static boolean usesRayReconstruction() {
        return Objects.equals(INSTANCE.getActivePresetName(), Presets.RT_DLSSRR.key);
    }

    public static native boolean isRayReconstructionAvailable();

    /** Whether DLSS can upscale without Ray Reconstruction: a graphics driver may bring Ray Reconstruction alone. */
    public static native boolean isDlssSuperResolutionAvailable();

    /** Which DLSS the renderer starts: the graphics driver's own, where it has one, or the downloaded one. */
    public static native void useDriverDlss(boolean use);

    /** The version of the DLSS that came with the graphics driver, or an empty text without one. */
    public static native String driverDlssVersion();

    /**
     * The pipeline for a GPU without Ray Reconstruction (RT_DLSSRR is the default where it runs): NRD with the best
     * upscaler there is. DLSS super resolution where NGX offers it without Ray Reconstruction; XeSS before FSR on an
     * Intel GPU, which runs it on its matrix units; FSR before XeSS everywhere else; NRD alone without any of them.
     */
    static String getBestAvailablePresetName() {
        if (isPresetAvailable(Presets.RT_GSR.key)) {
            return Presets.RT_GSR.key;
        }
        if (isPresetAvailable(Presets.RT_NRD_DLSS.key)) {
            return Presets.RT_NRD_DLSS.key;
        }
        if (isPresetAvailable(Presets.RT_DLSSRR.key)) {
            // The driver's DLSS: Ray Reconstruction is all it has.
            return Presets.RT_DLSSRR.key;
        }
        if (com.g2806.radiante.client.render.RadianteRenderer.isIntelGpu()
                && isPresetAvailable(Presets.RT_NRD_XESS.key)) {
            return Presets.RT_NRD_XESS.key;
        }
        if (isPresetAvailable(Presets.RT_NRD_FSR.key)) {
            return Presets.RT_NRD_FSR.key;
        }
        if (isPresetAvailable(Presets.RT_NRD_XESS.key)) {
            return Presets.RT_NRD_XESS.key;
        }
        if (isPresetAvailable(Presets.RT_NRD.key)) {
            return Presets.RT_NRD.key;
        }
        return null;
    }

    static void assembleBestAvailablePreset(String reason) {
        String fallbackPresetName = getBestAvailablePresetName();
        if (fallbackPresetName == null) {
            throw new RuntimeException("No compatible preset is available.");
        }

        if (reason != null && !reason.isEmpty()) {
            RadianteClient.LOGGER.warn(reason + " Fallback preset: " + fallbackPresetName);
        }
        PresetAssembly.assemblePresetByKeyInternal(fallbackPresetName);
    }

    public static void connect(ImageConfig src, ImageConfig dst) {
        if (!Objects.equals(src.format, dst.format)) {
            throw new RuntimeException(
                    "Connected format does not match: " + src.format + " != " + dst.format);
        }
        if (!INSTANCE.moduleConnections.containsKey(src)) {
            INSTANCE.moduleConnections.put(src, new ArrayList<>());
        }
        INSTANCE.moduleConnections.get(src).add(dst);
    }

    public static void connectOutput(ImageConfig src) {
        if (!Objects.equals(src.format, "R8G8B8A8_UNORM")
                && !Objects.equals(src.format, "R16G16B16A16_SFLOAT")) {
            throw new RuntimeException("Invalid output format.");
        }
        src.finalOutput = true;
    }

    static AttributeConfig findAttribute(Module module, String name) {
        if (module == null || module.attributeConfigs == null) {
            return null;
        }
        for (AttributeConfig attributeConfig : module.attributeConfigs) {
            if (attributeConfig != null && Objects.equals(attributeConfig.name, name)) {
                return attributeConfig;
            }
        }
        return null;
    }

    public static Module getRayTracingModule() {
        for (Module module : INSTANCE.modules) {
            if (module != null && Objects.equals(module.name, RAY_TRACING_MODULE_NAME)) {
                return module;
            }
        }
        return null;
    }

    public static void assembleDefault() {
        String defaultPresetName = processPresetName(null);
        if (defaultPresetName == null) {
            assembleBestAvailablePreset("Default preset is unavailable.");
            return;
        }
        PresetAssembly.assemblePresetByKeyInternal(defaultPresetName);
    }

    public static void assembleNRDFSR() {
        if (!isPresetAvailable(Presets.RT_NRD_FSR.key)) {
            assembleBestAvailablePreset("NRD+FSR preset is unavailable.");
            return;
        }
        PresetAssembly.assemblePresetByKeyInternal(Presets.RT_NRD_FSR.key);
    }

    public static native void buildNative(long params);

    public static native void collectNativeModules();

    public static native boolean isNativeModuleAvailable(String name);

    /** Makes the module of an upscaler that was just downloaded available; false when only a restart can. */
    public static native boolean enableUpscalerNative(String name);

    public static native String getAttributes(String name, String[] attributes, String language);

    /**
     * Loads and compiles a shader pack as a build would, without touching the running pipeline: its configs.json,
     * the pack staged over its base, and every shader of both stages with these ray tracing attributes (name, value,
     * name, value...). It works in folders of its own, so it may run on any thread while frames are drawn. JSON:
     * {@code {"ok": bool, "error": text, "errors": [text], "shaders": n, "compiled": n}}.
     */
    public static native String validateShaderPackNative(String packPath, String[] attributes, String language);

    /**
     * The ray tracing module's attributes as {@link #validateShaderPackNative} takes them, with {@code packPath} as the
     * pack: the values in use when that is the active pack, else the module's own settings (the pack's attributes then
     * get their defaults). Reads the pipeline, so call it on the client thread.
     */
    public static String[] shaderPackValidationAttributes(String packPath) {
        Module module = getRayTracingModule();
        boolean active = ShaderPackLibrary.samePack(packPath, shaderPackPath());
        List<AttributeConfig> source = module == null ? List.of()
            : active || module.staticAttributeConfigs == null ? module.attributeConfigs : module.staticAttributeConfigs;
        List<String> values = new ArrayList<>();
        if (source != null) {
            for (AttributeConfig attribute : source) {
                if (attribute == null || attribute.name == null
                    || attribute.name.equals(RAY_TRACING_SHADER_PACK_PATH_ATTRIBUTE)) {
                    continue;
                }
                String value = active ? PipelineBuild.valueForBuild(attribute) : attribute.value;
                values.add(attribute.name);
                values.add(value != null ? value : "");
            }
        }
        values.add(RAY_TRACING_SHADER_PACK_PATH_ATTRIBUTE);
        values.add(packPath);
        if (active && debugViewShown()) {
            values.add(DEBUG_VIEW_ATTRIBUTE);
            values.add(debugView);
        }
        return values.toArray(String[]::new);
    }

    /** The language code the renderer reads pack names in, for {@link #validateShaderPackNative}. */
    public static String languageCode() {
        return ModuleAttributes.getCurrentLanguageCode();
    }

    /**
     * Asks for the pipeline to be built again although no value changed: the active folder pack's files did
     * ({@code ShaderPackHotReload}). {@link #build()} reads the pack afresh.
     */
    public static void requestRebuild() {
        INSTANCE.structuralChange = true;
    }

    /**
     * Shows a debug view as the picture instead of the lit world: one the shader pack lists in its configs.json
     * ({@code debug_views}), such as Radiante PT's guide images ("albedo", "normal"...), which packs that extend it
     * inherit. Not saved: a session's debugging never outlives it. The renderer reads it as an attribute of the ray
     * tracing module that no file lists.
     */
    public static final String DEBUG_VIEW_ATTRIBUTE = "render_pipeline.module.ray_tracing.attribute.debug_view";
    public static final String DEBUG_VIEW_OFF = "off";
    static String debugView = DEBUG_VIEW_OFF;
    /** The active pack's debug views, as the renderer read them from it at the last build. */
    static volatile List<String> shaderPackDebugViews = List.of();

    public static String debugView() {
        return debugView;
    }

    /** Sets the debug view; true when it changed, which takes a build. */
    public static boolean setDebugView(String view) {
        String value = view == null || view.isBlank() ? DEBUG_VIEW_OFF : view;
        if (value.equals(debugView)) {
            return false;
        }
        logSettingChange(DEBUG_VIEW_ATTRIBUTE, debugView, value);
        debugView = value;
        INSTANCE.structuralChange = true;
        return true;
    }

    /** Whether a view is chosen that the tracer in use has. One it has not would leave the picture black. */
    static boolean debugViewShown() {
        return !DEBUG_VIEW_OFF.equals(debugView) && !(usesFlux() && FluxSettings.hasNoView(debugView));
    }

    /** Every view {@link #setDebugView} takes for the active pack and the tracer in use, in the pack's order. */
    public static List<String> availableDebugViews() {
        return usesFlux() ? shaderPackDebugViews.stream().filter(view -> !FluxSettings.hasNoView(view)).toList()
            : shaderPackDebugViews;
    }

    /**
     * Sets a runtime attribute in the running renderer, from the next frame. False when it was not applied (no
     * pipeline yet, or the attribute is compiled into the shader pack): the value then needs a full build.
     */
    public static native boolean setRuntimeAttribute(String name, String value);

    /**
     * Starts compiling, in the background, the shaders and ray tracing pipelines the described pipeline will need
     * (the same block {@link #buildNative(long)} takes), while frames keep using the current pipeline. False when
     * there is nothing it can warm (no ray tracing pipeline running, another shader pack, SHaRC switched).
     */
    public static native boolean prewarmNative(long params);

    /**
     * Writes the newest prewarm's state into {@code out} (length 5): {@link #PREWARM_IDLE} and the other states, then
     * shaders compiled, shaders to compile, pipelines built and pipelines to build.
     */
    public static native void prewarmStatus(int[] out);

    /** GPU time of the world pipeline over the last 60 frames, with its main stages; empty before the first. */
    public static native String gpuStats();

    /** TLAS instances, entity BLAS built last frame, the renderer's device memory used and its budget in MB. */
    public static native long[] sceneStats();

    public static final int PREWARM_IDLE = 0;
    public static final int PREWARM_RUNNING = 1;
    public static final int PREWARM_DONE = 2;
    public static final int PREWARM_FAILED = 3;
    public static final int PREWARM_CANCELLED = 4;

    public static void getModuleAttributes() {
        for (Module module : INSTANCE.modules) {
            ModuleAttributes.getModuleAttributes(module);
        }
    }

    public String getActivePresetName() {
        return activePresetName;
    }

    /** Assembles a preset, keeping the module settings it shares with the current one; the caller builds it. */
    public static void switchToPresetMode(String presetName) {
        List<PresetStoredModule> carryOverModules = PipelineStore.capturePresetModules();

        INSTANCE.mode = PipelineMode.PRESET;
        assemblePreset(processPresetName(presetName));

        PipelineConfigStorage storage = PipelineStore.loadConfigStorage();
        if (storage != null && Objects.equals(storage.mode, PipelineMode.PRESET.name())
                && Objects.equals(storage.presetName, INSTANCE.activePresetName)) {
            PipelineStore.applyPresetModuleOverrides(storage.presetModules);
            normaliseRayReconstruction();
        }

        PipelineStore.applyPresetModuleOverrides(carryOverModules);
        normaliseRayReconstruction();
    }

    public static void assemblePreset(String presetName) {
        String processedPresetName = processPresetName(presetName);
        if (processedPresetName == null) {
            assembleBestAvailablePreset("Requested preset is unavailable.");
            return;
        }

        PresetAssembly.assemblePresetByKeyInternal(processedPresetName);
    }

    public static String processPresetName(String presetName) {
        String requestedPresetName = presetName;
        if (requestedPresetName == null || requestedPresetName.isEmpty()) {
            requestedPresetName = byDefault(Presets.RT_DLSSRR, usesFlux()).key;
        }

        // Checked against the enum rather than a hand written list: a preset missing from that list was silently
        // rewritten to DLSS_RR, which is how a newly added one looks like it was never selected at all.
        boolean known = false;
        for (Presets preset : Presets.values()) {
            if (Objects.equals(requestedPresetName, preset.key)) {
                known = true;
                break;
            }
        }
        if (!known) {
            requestedPresetName = byDefault(Presets.RT_DLSSRR, usesFlux()).key;
        }

        if (isPresetAvailable(requestedPresetName)) {
            return requestedPresetName;
        }

        return getBestAvailablePresetName();
    }

    /**
     * Which NGX feature the DLSS module creates is decided by the preset, not by the player and not by whatever a
     * previous pipeline happened to save. Stored attribute overrides are applied after a preset is assembled, so
     * without this a pipeline saved under ray reconstruction would drag it into the preset that must not have it -
     * DLSS would then denoise a picture NRD had already cleaned.
     */
    static void normaliseRayReconstruction() {
        boolean wanted = Objects.equals(Presets.RT_DLSSRR.key, INSTANCE.activePresetName);
        for (Module module : INSTANCE.modules) {
            if (module != null && Objects.equals(module.name, DLSS_MODULE_NAME)) {
                setRayReconstructionOn(module, wanted);
            }
        }
    }

    public static void savePipeline() {
        PipelineStore.savePipeline();
    }

    /**
     * Raised whenever a release changes the defaults of stored pipeline or shader pack settings (the tuning towards
     * Bedrock RTX, for one). Settings saved under an older one are forgotten once, so an update brings the new
     * defaults instead of the values a previous version wrote down; see Options.settingsDefaultsVersion.
     */
    public static final int SETTINGS_DEFAULTS_VERSION = 3;

    /** The entry of STORED_DEFAULT_CHANGES that is a whole Light Style (PipelineStore.moveStoredLightStyle). */
    private static final String LIGHT_STYLE_CHANGE = "light_style";

    /**
     * Single shader pack settings whose default a release changed, each with the old default and the new one, in the
     * order they changed. A shader pack's settings file holds every value, the defaults too, so a new default reached
     * no one who had played before: a value stored at the old default is moved to the new one, once
     * (Options.storedDefaultChanges); one the player chose stays.
     */
    private static final String[][] STORED_DEFAULT_CHANGES = {
        // The rain's marks gone within half a minute of the rain, not three.
        {"render_pipeline.module.ray_tracing.attribute.rain_drying_time", "180.0", "30.0"},
        // The veil the light shafts lay over the first blocks by day, a third thinner.
        {"render_pipeline.module.ray_tracing.attribute.light_shafts", "0.015", "0.01"},
        // Balanced is the default Light Style, not Cinematic: five values that only mean it together.
        {LIGHT_STYLE_CHANGE},
        // The same veil thinner again, by two fifths: it still showed on a clear day.
        {"render_pipeline.module.ray_tracing.attribute.light_shafts", "0.01", "0.006"},
    };

    /** Forgets settings stored under older defaults, once; called before the pipeline is first loaded. */
    public static void migrateStoredDefaults() {
        boolean changed = false;
        if (Options.settingsDefaultsVersion < SETTINGS_DEFAULTS_VERSION) {
            PipelineStore.forgetStoredSettings();
            Options.settingsDefaultsVersion = SETTINGS_DEFAULTS_VERSION;
            changed = true;
        }
        for (int i = Math.max(Options.storedDefaultChanges, 0); i < STORED_DEFAULT_CHANGES.length; i++) {
            String[] change = STORED_DEFAULT_CHANGES[i];
            if (change[0].equals(LIGHT_STYLE_CHANGE)) {
                PipelineStore.moveStoredLightStyle();
            } else {
                PipelineStore.replaceStoredDefault(change[0], change[1], change[2]);
            }
            changed = true;
        }
        if (Options.storedDefaultChanges != STORED_DEFAULT_CHANGES.length) {
            Options.storedDefaultChanges = STORED_DEFAULT_CHANGES.length;
            changed = true;
        }
        if (changed) {
            Options.overwriteConfig();
        }
    }

    /** Every pipeline and shader pack setting back to a fresh install's, and the pipeline rebuilt with them. */
    public static void resetToDefaults() {
        PipelineStore.forgetStoredSettings();
        loadPipeline();
    }

    public static void loadPipeline() {
        if (assembleStored()) {
            build();
        }
    }

    /** Puts together what is stored, or a new install's; whether it is to be built now. */
    static boolean assembleStored() {
        if (com.g2806.radiante.client.render.GpuCrashGuard.safeMode()) {
            // The GPU was lost in the sessions before: a fresh install's pipeline, on the built-in pack at its
            // defaults (PipelineShaderPack.settingsFileOf names no settings file now), without frame generation. Not
            // a plainer preset: its shaders are not in the bundle compiled with Radiante, and building them held the
            // first safe start for minutes with nothing on screen, much like the hang it stands in for.
            INSTANCE.mode = PipelineMode.PRESET;
            INSTANCE.flux = fluxDraws(true, null);
            assembleDefault();
            return true;
        }
        PipelineConfigStorage storage = PipelineStore.loadConfigStorage();
        // Before anything is put together: it says what a preset is made of, and which ones there are.
        // A new install starts with Flux. One that says nothing of a tracer was saved before there were two: it stays with
        // the path tracer, which is what it was set up for.
        String tracer = storage == null ? FLUX
            : PipelineStore.storedValue(storage, RAY_TRACING_MODULE_NAME, RtAttributes.TRACER_ATTRIBUTE);
        INSTANCE.flux = fluxDraws(FLUX.equals(tracer),
            PipelineStore.storedValue(storage, RAY_TRACING_MODULE_NAME, RAY_TRACING_SHADER_PACK_PATH_ATTRIBUTE));

        if (storage == null) {
            INSTANCE.mode = PipelineMode.PRESET;
            assembleDefault();
            savePipeline();
            return false;
        }

        PipelineMode loadedMode = PipelineMode.fromString(storage.mode);
        INSTANCE.mode = loadedMode;
        if (storage.presetName != null && !storage.presetName.isEmpty()) {
            INSTANCE.activePresetName = processPresetName(storage.presetName);
        }

        if (loadedMode == PipelineMode.PRESET) {
            assemblePreset(INSTANCE.activePresetName);
            PipelineStore.applyPresetModuleOverrides(storage.presetModules);
            normaliseRayReconstruction();
            keepPathTracer(tracer);
            return true;
        }

        if (storage.pipeline != null) {
            PipelineStore.applyPipelineStorage(storage.pipeline);
            keepPathTracer(tracer);
            return true;
        }

        // fallback
        assembleDefault();
        keepPathTracer(tracer);
        return true;
    }

    /** Writes the path tracer down as the choice of an install that never made one, where the module's default is Flux. */
    private static void keepPathTracer(String stored) {
        if (stored == null && !host.phone()) {
            setModuleValue(RAY_TRACING_MODULE_NAME, RtAttributes.TRACER_ATTRIBUTE, PATH_TRACER);
        }
    }

    public enum PipelineMode {
        PIPELINE,
        PRESET;

        static PipelineMode fromString(String s) {
            if (s == null) {
                return PRESET;
            }
            try {
                return PipelineMode.valueOf(s.toUpperCase(Locale.ROOT));
            } catch (Exception ignored) {
                return PRESET;
            }
        }
    }

    public static class PipelineConfigStorage {
        // new format
        public String mode;
        public String presetName;
        public PipelineStorage pipeline;
        public List<PresetStoredModule> presetModules;

        public List<StoredModule> modules;
        public List<StoredConnection> moduleConnections;
        public String finalOutputModuleId;
        public String finalOutputImageName;

        void migrateLegacyFields() {
            if (pipeline != null) {
                return;
            }
            if (modules == null || modules.isEmpty()) {
                return;
            }

            PipelineStorage ps = new PipelineStorage();
            ps.modules = modules;
            ps.moduleConnections = moduleConnections != null ? moduleConnections : new ArrayList<>();
            ps.finalOutputModuleId = finalOutputModuleId;
            ps.finalOutputImageName = finalOutputImageName;

            pipeline = ps;

            // default mode for legacy, pipeline
            if (mode == null) {
                mode = "PIPELINE";
            }
        }
    }

    public static class PresetStoredModule {
        public String entryName;
        public List<StoredAttribute> attributes;
    }

    public static class PipelineStorage {
        public List<StoredModule> modules;
        public List<StoredConnection> moduleConnections;
        public String finalOutputModuleId;
        public String finalOutputImageName;
    }

    public static class StoredModule {
        public String id;
        public String entryName;
        public double x;
        public double y;
        public List<StoredAttribute> attributes;
    }

    public static class StoredAttribute {
        public String type;
        public String name;
        public String value;
    }

    public static class StoredConnection {
        public String srcModuleId;
        public String srcImageName;
        public String dstModuleId;
        public String dstImageName;
    }
}
