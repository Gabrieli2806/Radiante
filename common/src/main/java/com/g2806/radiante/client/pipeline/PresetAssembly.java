package com.g2806.radiante.client.pipeline;

import static com.g2806.radiante.client.pipeline.Pipeline.DLSS_MODULE_NAME;
import static com.g2806.radiante.client.pipeline.PipelineSettings.FSR_MODULE_NAME;
import static com.g2806.radiante.client.pipeline.Pipeline.INSTANCE;
import static com.g2806.radiante.client.pipeline.Pipeline.POST_RENDER_MODULE_NAME;
import static com.g2806.radiante.client.pipeline.Pipeline.RAY_TRACING_MODULE_NAME;
import static com.g2806.radiante.client.pipeline.Pipeline.TONE_MAPPING_MODULE_NAME;
import static com.g2806.radiante.client.pipeline.PipelineSettings.XESS_MODULE_NAME;
import static com.g2806.radiante.client.pipeline.Pipeline.addModule;
import static com.g2806.radiante.client.pipeline.Pipeline.clear;
import static com.g2806.radiante.client.pipeline.Pipeline.connect;
import static com.g2806.radiante.client.pipeline.Pipeline.connectOutput;
import static com.g2806.radiante.client.pipeline.PipelineSettings.setRayReconstructionOn;

import java.util.List;

/**
 * The modules and connections of each preset ({@link Presets}): which modules a pipeline is made of and which image
 * of one feeds which input of the next. Whether a preset can run here, and which one to fall back to, is
 * {@link Pipeline}'s to decide; this only lays out the one it asks for.
 */
final class PresetAssembly {

    private PresetAssembly() {
    }

    /** The module that upscales a preset, or null for the one that draws at full size. */
    static String upscalerOf(Presets preset) {
        return preset.usesDlss() ? DLSS_MODULE_NAME : preset.usesFsr() ? FSR_MODULE_NAME
                : preset == Presets.RT_NRD_XESS ? XESS_MODULE_NAME : null;
    }

    /**
     * Radiante Flux hands over the finished light, so nothing stands between it and the upscaler. With Ray
     * Reconstruction it hands the light over as traced, with the guides that is cleaned by.
     */
    private static void assemble(Presets preset) {
        clear();

        Module rayTracingModule = addModule(RAY_TRACING_MODULE_NAME);

        String upscaler = upscalerOf(preset);
        Module upscalerModule = upscaler == null ? null : addModule(upscaler);

        Module toneMappingModule = addModule(TONE_MAPPING_MODULE_NAME);

        Module postRenderModule = addModule(POST_RENDER_MODULE_NAME);

        rayTracingModule.x = 100;
        rayTracingModule.y = 220;
        if (upscalerModule != null) {
            upscalerModule.x = 380;
            upscalerModule.y = 220;
        }
        toneMappingModule.x = 660;
        toneMappingModule.y = 120;
        postRenderModule.x = 660;
        postRenderModule.y = 300;

        INSTANCE.activePresetName = preset.key;

        if (upscalerModule == null) {
            finishWith(rayTracingModule, "radiance", "", toneMappingModule, postRenderModule);
            return;
        }

        boolean dlss = preset.usesDlss();
        connect(rayTracingModule.getOutputImageConfig("radiance"),
                upscalerModule.getInputImageConfig(dlss ? "radiance" : "color"));
        connect(rayTracingModule.getOutputImageConfig("linear_depth"),
                upscalerModule.getInputImageConfig(dlss ? "linear_depth" : "depth"));
        connect(rayTracingModule.getOutputImageConfig("first_hit_depth"),
                upscalerModule.getInputImageConfig("first_hit_depth"));
        connect(rayTracingModule.getOutputImageConfig("motion_vector"),
                upscalerModule.getInputImageConfig("motion_vector"));
        connect(rayTracingModule.getOutputImageConfig("normal_roughness"),
                upscalerModule.getInputImageConfig("normal_roughness"));
        if (dlss) {
            boolean rayReconstruction = preset == Presets.RT_DLSSRR;
            setRayReconstructionOn(upscalerModule, rayReconstruction);
            if (rayReconstruction) {
                // Super resolution reads none of these, and a connected image is made at full size and written.
                for (String guide : RAY_RECONSTRUCTION_GUIDES) {
                    connect(rayTracingModule.getOutputImageConfig(guide), upscalerModule.getInputImageConfig(guide));
                }
            }
        }

        finishWith(upscalerModule, dlss ? "processed" : "upscaled_radiance", "upscaled_", toneMappingModule,
                postRenderModule);
    }

    /** What of the DLSS module's images only Ray Reconstruction reads. */
    static final List<String> RAY_RECONSTRUCTION_GUIDES =
            List.of("diffuse_albedo_metallic", "specular_albedo", "specular_hit_depth");

    /**
     * Tone mapping and post render, fed by the module before them: its picture, and the depth, motion and normals named
     * as the ray tracing module names them after {@code prefix}.
     */
    private static void finishWith(Module source, String picture, String prefix, Module toneMappingModule,
                                   Module postRenderModule) {
        connect(source.getOutputImageConfig(picture),
                toneMappingModule.getInputImageConfig("denoised_radiance"));
        connect(source.getOutputImageConfig(picture),
                postRenderModule.getInputImageConfig("hdr_input"));
        for (String guide : List.of("first_hit_depth", "motion_vector", "normal_roughness")) {
            connect(source.getOutputImageConfig(prefix + guide), postRenderModule.getInputImageConfig(guide));
        }

        connect(toneMappingModule.getOutputImageConfig("mapped_output"),
                postRenderModule.getInputImageConfig("ldr_input"));

        connectOutput(postRenderModule.getOutputImageConfig("post_rendered"));
    }

    static void assemblePresetByKeyInternal(String presetName) {
        Presets preset = Presets.byKey(presetName);
        if (preset == null) {
            throw new RuntimeException("Unsupported preset: " + presetName);
        }
        assemble(preset);
    }
}
