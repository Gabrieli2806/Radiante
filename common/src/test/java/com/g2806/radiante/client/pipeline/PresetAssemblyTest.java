package com.g2806.radiante.client.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.option.SettingsCode;
import com.g2806.radiante.client.pipeline.config.AttributeConfig;
import com.g2806.radiante.client.pipeline.config.ImageConfig;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Each preset is put together by hand in {@link PresetAssembly}: which modules, and which image of one goes into
 * which image of the next, by name. A name that no longer exists in a module's YAML, two sources for one input or an
 * input left without one only showed when the game built that pipeline. This assembles every preset from the modules'
 * shipped YAML, with a renderer that has every module, and checks the result holds together.
 */
class PresetAssemblyTest {

    @TempDir
    static Path folder;

    private static Path folderBefore;
    private static boolean superResolution = true;
    private static boolean onAPhone;
    private static boolean rayReconstruction = true;
    private static boolean nrd = true;
    /** What a shader pack answers for its attributes, as the renderer's JSON; null for none. */
    private static String packAttributes;

    @BeforeAll
    static void aRendererWithEveryModule() throws IOException {
        Path modules = Files.createDirectories(folder.resolve("modules"));
        try (Stream<Path> shipped = Files.list(Path.of("src/main/resources/modules"))) {
            for (Path file : shipped.toList()) {
                Files.copy(file, modules.resolve(file.getFileName().toString()));
            }
        }
        folderBefore = RadianteClient.radianceDir;
        RadianteClient.radianceDir = folder;
        Pipeline.host = new Pipeline.Host() {
            @Override
            public boolean hasModule(String name) {
                return nrd || !name.equals(Pipeline.NRD_MODULE_NAME);
            }

            @Override
            public String attributes(String name, String[] attributes, String language) {
                // Without any beyond the YAML's: what the modules without a shader pack answer.
                return name.equals(Pipeline.RAY_TRACING_MODULE_NAME) ? packAttributes : null;
            }

            @Override
            public boolean rayReconstruction() {
                return rayReconstruction;
            }

            @Override
            public boolean dlssSuperResolution() {
                return superResolution;
            }

            @Override
            public boolean phone() {
                return onAPhone;
            }

            @Override
            public boolean flux() {
                return true;
            }

            @Override
            public boolean packHasFlux(String pack) {
                return !OTHER_PACK.equals(pack);
            }

            @Override
            public String language() {
                return "en_us";
            }
        };
        Pipeline.reloadAllModuleEntries();
    }

    /** A shader pack with a pipeline of its own and nothing for Flux. */
    private static final String OTHER_PACK = "shaderpacks/other.zip";

    @AfterEach
    void radiantePtAgain() {
        onAPhone = false;
        superResolution = true;
        rayReconstruction = true;
        nrd = true;
        packAttributes = null;
        Pipeline.switchTracer(false, null);
    }

    @AfterAll
    static void theRealRendererAgain() {
        Pipeline.host = Pipeline.RENDERER;
        RadianteClient.radianceDir = folderBefore;
        Pipeline.clear();
    }

    @Test
    void everyPresetIsOfferedWhenTheRendererHasItsModules() {
        for (boolean phone : new boolean[] {false, true}) {
            onAPhone = phone;
            for (Presets preset : Presets.values()) {
                assertEquals(phone == (preset == Presets.RT_GSR), Pipeline.isPresetAvailable(preset.key),
                    preset.name + (phone ? " on a phone" : " on a PC"));
            }
        }
        onAPhone = false;
    }

    @Test
    void theDriversDlssIsRayReconstructionAlone() {
        superResolution = false;
        try {
            assertTrue(Pipeline.isPresetAvailable(Presets.RT_DLSSRR.key));
            assertFalse(Pipeline.isPresetAvailable(Presets.RT_NRD_DLSS.key));
            assertEquals(Presets.RT_DLSSRR.key, Pipeline.getBestAvailablePresetName());
        } finally {
            superResolution = true;
        }
    }

    @Test
    void aNewPackKeepsWhatThePlayerChangedAndItsOwnLook() {
        java.util.function.BiFunction<String, String, AttributeConfig> attribute = (name, value) -> {
            AttributeConfig config = new AttributeConfig();
            config.name = name;
            config.value = value;
            return config;
        };
        List<AttributeConfig> attributes = List.of(attribute.apply("bounces", "4"), attribute.apply("carved", "true"),
            attribute.apply("fog", "9"), attribute.apply("neon", "1"));
        ModuleAttributes.carryToNewPack(attributes,
            Map.of("bounces", "2", "carved", "true", "fog", "3", "gone", "5"),
            Map.of("bounces", "4", "carved", "true", "fog", "1", "gone", "1"),
            Map.of("bounces", "4", "carved", "true", "fog", "9", "neon", "1"));
        assertEquals(List.of("2", "true", "9", "1"), attributes.stream().map(a -> a.value).toList());
    }

    @Test
    void everyPresetHoldsTogether() {
        for (boolean flux : new boolean[] {false, true}) {
            for (Presets preset : Presets.values()) {
                if (flux && preset == Presets.RT_GSR) {
                    continue;
                }
                Pipeline.switchTracer(flux, preset.key);
                holdsTogether(preset, flux);
            }
        }
    }

    private static void holdsTogether(Presets preset, boolean flux) {
        {
            PresetAssembly.assemblePresetByKeyInternal(preset.key);
            Pipeline pipeline = Pipeline.INSTANCE;
            String where = preset.name + (flux ? " with Flux: " : ": ");
            assertEquals(preset.key, pipeline.activePresetName, where + "the preset it says it is");
            assertFalse(pipeline.modules.isEmpty(), where + "no modules");

            Set<ImageConfig> outputs = new HashSet<>();
            Set<ImageConfig> inputs = new HashSet<>();
            int finalOutputs = 0;
            for (Module module : pipeline.modules) {
                outputs.addAll(module.outputImageConfigs);
                inputs.addAll(module.inputImageConfigs);
                for (ImageConfig output : module.outputImageConfigs) {
                    finalOutputs += output.finalOutput ? 1 : 0;
                }
            }
            assertEquals(1, finalOutputs, where + "one image is the picture the pipeline ends with");

            Map<ImageConfig, ImageConfig> sourceOf = new HashMap<>();
            for (Map.Entry<ImageConfig, List<ImageConfig>> connection : pipeline.moduleConnections.entrySet()) {
                ImageConfig source = connection.getKey();
                assertNotNull(source, where + "a connection from an image its module does not have");
                assertTrue(outputs.contains(source), where + source.name + " is not an output of a module in it");
                for (ImageConfig target : connection.getValue()) {
                    assertNotNull(target, where + source.name + " goes to an image its module does not have");
                    assertTrue(inputs.contains(target), where + target.name + " is not an input of a module in it");
                    assertEquals(source.format, target.format,
                        where + source.name + " -> " + target.name + " join images of different formats");
                    assertTrue(sourceOf.put(target, source) == null, where + target.name + " has two sources");
                }
            }
            for (Module module : pipeline.modules) {
                if (module.inputImageConfigs.isEmpty()) {
                    continue;
                }
                boolean fed = module.inputImageConfigs.stream().anyMatch(sourceOf::containsKey);
                assertTrue(fed, where + module.name + " takes no image from another module");
            }
            numbersItsImages(where);
        }
    }

    /** What the renderer is handed: every image with a number of its own, none left out, and a format for each. */
    private static void numbersItsImages(String where) {
        PipelineBuild.connectFogTransmission();
        PipelineBuild.Layout layout = PipelineBuild.layOut();
        Set<Integer> used = new HashSet<>();
        for (Module module : layout.modules()) {
            for (ImageConfig input : module.inputImageConfigs) {
                Integer id = layout.imageIds().get(input);
                assertNotNull(id, where + module.name + " reads " + input.name + ", which has no number");
                used.add(id);
            }
            for (ImageConfig output : module.outputImageConfigs) {
                used.add(layout.imageIds().get(output));
            }
        }
        for (int id = 0; id < layout.formats().size(); id++) {
            assertTrue(used.contains(id), where + "no module has image " + id);
        }
        assertEquals(layout.formats().size(), used.size(), where + "images without a format");
    }

    private static boolean has(String module) {
        return module(module) != null;
    }

    private static Module module(String name) {
        return Pipeline.INSTANCE.modules.stream().filter(module -> module.name.equals(name)).findFirst().orElse(null);
    }

    private static boolean connected(Module module, String input) {
        ImageConfig image = module.getInputImageConfig(input);
        return Pipeline.INSTANCE.moduleConnections.values().stream().anyMatch(targets -> targets.contains(image));
    }

    /** The value the renderer is given, which is not always the one stored. */
    private static String built(String attribute) {
        return PipelineBuild.attributesForBuild(Pipeline.getRayTracingModule()).stream()
            .filter(config -> config.name.equals(attribute)).findFirst().orElseThrow().value;
    }

    @Test
    void fluxHasEveryUpscalerWithoutNrd() {
        nrd = false;
        assertFalse(Pipeline.isPresetAvailable(Presets.RT_NRD_FSR.key, false), "Radiante PT needs NRD there");
        for (Presets preset : List.of(Presets.RT_DLSSRR, Presets.RT_NRD_DLSS, Presets.RT_NRD_FSR, Presets.RT_NRD_XESS,
            Presets.RT_NRD)) {
            assertTrue(Pipeline.isPresetAvailable(preset.key, true), preset.name);
            Pipeline.switchTracer(true, preset.key);
            assertTrue(Pipeline.usesFlux());
            assertTrue(Pipeline.fluxChosen(), "the choice is in the module the pipeline is saved from");
            assertEquals(preset.key, Pipeline.INSTANCE.activePresetName);
            assertFalse(has(Pipeline.NRD_MODULE_NAME) || has(Pipeline.TEMPORAL_ACCUMULATION_MODULE_NAME), preset.name);
            String upscaler = PresetAssembly.upscalerOf(preset);
            assertTrue(upscaler == null || has(upscaler), preset.name);
            assertEquals(upscaler == null ? 3 : 4, Pipeline.INSTANCE.modules.size(), preset.name);
        }
    }

    @Test
    void onlyRayReconstructionGetsItsGuidesFromFlux() {
        for (boolean on : new boolean[] {false, true}) {
            Pipeline.switchTracer(true, on ? Presets.RT_DLSSRR.key : Presets.RT_NRD_DLSS.key);
            Module dlss = module(Pipeline.DLSS_MODULE_NAME);
            for (String guide : PresetAssembly.RAY_RECONSTRUCTION_GUIDES) {
                assertEquals(on, connected(dlss, guide), guide);
            }
            assertEquals(on ? "render_pipeline.true" : "render_pipeline.false",
                PipelineSettings.getModuleValue(Pipeline.DLSS_MODULE_NAME, PipelineSettings.RAY_RECONSTRUCTION_ATTRIBUTE));
        }
    }

    @Test
    void rayReconstructionGetsFluxsLightAsTracedAndThePlayersChoiceStays() {
        packAttributes = """
            {"attributes": [
              {"name": "%s", "type": "bool", "default_value": "render_pipeline.false"},
              {"name": "%s", "type": "bool", "default_value": "render_pipeline.false"}]}
            """.formatted(RtAttributes.FLUX_FULL_LIGHT_ATTRIBUTE, RtAttributes.FLUX_RAW_LIGHT_ATTRIBUTE);
        Pipeline.switchTracer(true, Presets.RT_DLSSRR.key);
        assertEquals("render_pipeline.true", built(RtAttributes.FLUX_RAW_LIGHT_ATTRIBUTE));
        assertEquals("render_pipeline.true", built(RtAttributes.FLUX_FULL_LIGHT_ATTRIBUTE));
        assertFalse(PipelineSettings.isShaderPackToggleOn(RtAttributes.FLUX_FULL_LIGHT_ATTRIBUTE));
        Pipeline.switchTracer(true, Presets.RT_NRD_FSR.key);
        assertEquals("render_pipeline.false", built(RtAttributes.FLUX_RAW_LIGHT_ATTRIBUTE));
        assertEquals("render_pipeline.false", built(RtAttributes.FLUX_FULL_LIGHT_ATTRIBUTE));
    }

    @Test
    void rayReconstructionIsTheDefaultWhereverItRuns() {
        assertEquals(Presets.RT_DLSSRR, Pipeline.byDefault(Presets.RT_DLSSRR, false));
        assertEquals(Presets.RT_DLSSRR, Pipeline.byDefault(Presets.RT_DLSSRR, true));
        superResolution = false;
        assertFalse(Pipeline.isPresetAvailable(Presets.RT_NRD_DLSS.key, true));
        assertEquals(Presets.RT_DLSSRR, Pipeline.byDefault(Presets.RT_NRD_DLSS, true));
        superResolution = true;
        rayReconstruction = false;
        assertEquals(Presets.RT_NRD_DLSS, Pipeline.byDefault(Presets.RT_DLSSRR, true));
        assertEquals(Presets.RT_NRD_DLSS, Pipeline.byDefault(Presets.RT_DLSSRR, false));
    }

    /** Flux is where a new install starts; one saved before there were two tracers never chose, and keeps the path tracer. */
    @Test
    void onlyANewInstallStartsWithFlux() throws IOException {
        Path before = Pipeline.PIPELINE_CONFIG_PATH;
        Path file = folder.resolve("pipeline.yaml");
        Pipeline.PIPELINE_CONFIG_PATH = file;
        try {
            Pipeline.assembleStored();
            assertTrue(Pipeline.usesFlux() && Pipeline.fluxChosen());
            assertEquals(Presets.RT_DLSSRR.key, Pipeline.INSTANCE.activePresetName);

            Pipeline.switchTracer(false, Presets.RT_DLSSRR.key);
            Pipeline.savePipeline();
            String saved = Files.readString(file);
            Files.writeString(file, saved.replaceAll("(?m)^  - name: \\S+\\.tracer\\R    type: .*\\R    value: .*\\R", ""));
            assertFalse(Files.readString(file).contains("attribute.tracer"));
            Pipeline.assembleStored();
            assertFalse(Pipeline.usesFlux() || Pipeline.fluxChosen());
        } finally {
            Pipeline.PIPELINE_CONFIG_PATH = before;
            Files.deleteIfExists(file);
        }
    }

    /** A settings code or a development script only sets the attribute; the build puts the rest right. */
    @Test
    void aBuildFollowsTheTracerSetByName() {
        Pipeline.switchTracer(false, Presets.RT_NRD_FSR.key);
        assertTrue(has(Pipeline.NRD_MODULE_NAME));
        PipelineSettings.setModuleValue(PipelineSettings.FSR_MODULE_NAME, PipelineSettings.FSR_MODE_ATTRIBUTE,
            PipelineSettings.FSR_MODES.get(3));
        PipelineSettings.setModuleValue(Pipeline.RAY_TRACING_MODULE_NAME, RtAttributes.TRACER_ATTRIBUTE, "flux");
        Pipeline.followTracer();
        assertTrue(Pipeline.usesFlux());
        assertFalse(has(Pipeline.NRD_MODULE_NAME));
        assertEquals(PipelineSettings.FSR_MODES.get(3), PipelineSettings.getModuleValue(PipelineSettings.FSR_MODULE_NAME,
            PipelineSettings.FSR_MODE_ATTRIBUTE), "a value not saved yet");
    }

    @Test
    void aPackWithNothingForFluxIsDrawnByRadiantePt() {
        Pipeline.switchTracer(true, Presets.RT_NRD_FSR.key);
        PipelineShaderPack.selectShaderPack(OTHER_PACK);
        Pipeline.followTracer();
        assertFalse(Pipeline.usesFlux());
        assertTrue(Pipeline.fluxChosen(), "Flux is back with the next pack that has it");
        assertEquals("pt", built(RtAttributes.TRACER_ATTRIBUTE), "and the renderer is told who draws now");
        assertTrue(has(Pipeline.NRD_MODULE_NAME));
        PipelineShaderPack.selectShaderPack(PipelineShaderPack.builtInShaderPackPath());
        Pipeline.followTracer();
        assertTrue(Pipeline.usesFlux());
        assertFalse(has(Pipeline.NRD_MODULE_NAME));
    }

    @Test
    void rayReconstructionOutlivesAPackFluxCannotDraw() {
        Pipeline.switchTracer(true, Presets.RT_DLSSRR.key);
        PipelineShaderPack.selectShaderPack(OTHER_PACK);
        Pipeline.followTracer();
        PipelineShaderPack.selectShaderPack(PipelineShaderPack.builtInShaderPackPath());
        Pipeline.followTracer();
        assertTrue(Pipeline.usesFlux());
        assertTrue(Pipeline.usesRayReconstruction());
    }

    /** A code from before there were two tracers is a look of Radiante PT; what a build sets by itself is not carried. */
    @Test
    void aSettingsCodeSaysWhichTracerItIsFor() throws IOException {
        assertEquals("pt", tracerOf("{\"rt\":{\"use_sharc\":\"render_pipeline.true\"}}"));
        assertEquals("flux", tracerOf("{\"rt\":{\"tracer\":\"flux\"}}"));
        assertEquals("pt", tracerOf("{\"rt\":{\"tracer\":\"another\",\"use_sharc\":\"render_pipeline.true\"}}"));
        packAttributes = """
            {"attributes": [{"name": "%s", "type": "bool", "default_value": "render_pipeline.false"}]}
            """.formatted(RtAttributes.FLUX_RAW_LIGHT_ATTRIBUTE);
        Pipeline.switchTracer(false, null);
        assertEquals(null, SettingsCode.parse(code("{\"rt\":{\"flux_raw_light\":\"render_pipeline.true\"}}")));
    }

    /** What the tracer becomes with the code, the other one being in use. */
    private static String tracerOf(String json) throws IOException {
        for (String now : new String[] {"pt", "flux"}) {
            Pipeline.switchTracer(now.equals("flux"), null);
            SettingsCode.Parsed parsed = SettingsCode.parse(code(json));
            assertNotNull(parsed);
            if (SettingsCode.differences(parsed, new SettingsCode.Now()).contains(RtAttributes.TRACER_ATTRIBUTE)) {
                return now.equals("flux") ? "pt" : "flux";
            }
        }
        return "none";
    }

    private static String code(String json) throws IOException {
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (DeflaterOutputStream out = new DeflaterOutputStream(packed, new Deflater(Deflater.DEFAULT_COMPRESSION, true))) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        }
        return "RADIANTE1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(packed.toByteArray());
    }

    @Test
    void aPhoneIsOfferedWhatFluxHasOnAComputer() {
        List<String> clouds = PipelineSettings.offeredCloudModes(true);
        onAPhone = true;
        assertTrue(Pipeline.usesFlux());
        assertEquals(clouds, PipelineSettings.offeredCloudModes(Pipeline.usesFlux()));
        assertEquals("render_pipeline.false", FluxSettings.phoneDefault(RtAttributes.PARALLAX_ATTRIBUTE));
        onAPhone = false;
        assertEquals(null, FluxSettings.phoneDefault(RtAttributes.PARALLAX_ATTRIBUTE));
    }

    /** The Medium level's own (gui.QualityPreset): no fog, no carved surfaces, and the rest as the pack has it. */
    @Test
    void aPhoneStartsAtTheMediumLevel() {
        assertTrue(PipelineSettings.volumetricFogByDefault());
        onAPhone = true;
        assertFalse(PipelineSettings.volumetricFogByDefault());
        assertEquals("render_pipeline.false", FluxSettings.phoneDefault(RtAttributes.PARALLAX_ATTRIBUTE));
        for (String same : List.of(RtAttributes.FLUX_SHARP_REFLECTIONS_ATTRIBUTE, RtAttributes.FLUX_FULL_LIGHT_ATTRIBUTE)) {
            assertEquals(null, FluxSettings.phoneDefault(same), same);
        }
        onAPhone = false;
    }
}
