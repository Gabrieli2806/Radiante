package com.g2806.radiante.client.pipeline;

import java.util.Map;

/**
 * What starts otherwise on a phone, where the pack's default is too heavy to play with: with these it starts at the
 * Medium level (gui.QualityPreset; a test checks it). Every setting is offered on every GPU all the same.
 */
public final class PhoneDefaults {

    private static final String RAY_TRACING = "render_pipeline.module.ray_tracing.attribute.";

    private static final Map<String, String> ON_A_PHONE = Map.of(
        "volumetric_light_mode", PipelineSettings.VOLUMETRIC_LIGHT_OFF,
        "enable_parallax", "render_pipeline.false",
        "flux_mirror_bounces", "0",
        "water_god_rays", "0.0");

    private PhoneDefaults() {
    }

    /** The default a phone has in place of the pack's for this setting; null for the pack's, and on any other GPU. */
    public static String of(String attribute) {
        return attribute == null || !attribute.startsWith(RAY_TRACING) || !Pipeline.host.phone() ? null
            : ON_A_PHONE.get(attribute.substring(RAY_TRACING.length()));
    }
}
