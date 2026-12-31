package com.g2806.radiante.client.pipeline;

/**
 * The pipelines there are. The NRD in their names is of the denoiser they had before Radiante Flux, which cleans its own
 * light: the names stay as they were, since players' files and settings codes hold them.
 */
public enum Presets {
    RT_DLSSRR("RT_DLSSRR", "render_pipeline.preset.rt_dlss"),
    RT_NRD("RT_NRD", "render_pipeline.preset.rt_nrd"),
    RT_NRD_FSR("RT_NRD_FSR", "render_pipeline.preset.rt_nrd_fsr"),
    RT_NRD_XESS("RT_NRD_XESS", "render_pipeline.preset.rt_nrd_xess"),
    // DLSS with Ray Reconstruction turned off: the ray tracer cleans its own light and DLSS only upscales. Not a pipeline
    // of its own in the settings, where it is the DLSS pipeline with the Ray Reconstruction option off.
    RT_NRD_DLSS("RT_NRD_DLSS", "render_pipeline.preset.rt_nrd_dlss"),
    // A phone's, and its only one: the shader pack's passes trace with ray queries and clean their own light, and
    // Snapdragon GSR 2 upscales in FSR's place.
    RT_GSR("RT_GSR", "render_pipeline.preset.rt_gsr"),
    ;

    public final String name;
    public final String key;

    Presets(String name, String key) {
        this.name = name;
        this.key = key;
    }

    /** Whether DLSS upscales this pipeline, with or without Ray Reconstruction. */
    public boolean usesDlss() {
        return this == RT_DLSSRR || this == RT_NRD_DLSS;
    }

    /** Whether the FSR module upscales this pipeline, with FSR or with GSR 2. */
    public boolean usesFsr() {
        return this == RT_NRD_FSR || this == RT_GSR;
    }

    /** The preset with this translation key, or null for an unknown one. */
    public static Presets byKey(String key) {
        for (Presets preset : values()) {
            if (preset.key.equals(key)) {
                return preset;
            }
        }
        return null;
    }
}
