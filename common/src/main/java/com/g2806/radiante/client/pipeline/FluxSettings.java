package com.g2806.radiante.client.pipeline;

import java.util.Map;
import java.util.Set;

/**
 * The settings of Radiante PT that do nothing in Radiante Flux (docs/dev/flux.md), whose frame is made of passes of its
 * own. The settings screen leaves them out while Flux draws, and says why under Advanced. Everything else is offered on
 * every GPU that runs Flux, a phone too: what is heavy for a phone only starts off or low there.
 */
public final class FluxSettings {

    private static final String RAY_TRACING = "render_pipeline.module.ray_tracing.attribute.";

    /** By the last part of their names. check_shaders.py --ray-query reads the list out of the shaders and compares. */
    static final Set<String> NOT_THERE = Set.of(
        // The march of the path tracer's fog, which Flux does with its air grid.
        "volumetric_light_samples", "froxel_fog",
        // How the path tracer shares out its rays and what its denoisers ask for.
        "num_ray_bounces", "mirror_extra_bounces", "cache_deep_bounces", "hand_samples",
        "restir", "restir_gi", "transparent_checkerboard", "transparent_split_mode",
        "nrd_signals");

    /** The module's own, which are not in the pack: the radiance cache of the path tracer. */
    private static final Set<String> OF_THE_MODULE = Set.of("use_sharc", "sharc_debug_mode");

    /** The debug views of what only the path tracer has; world/flux/debug.comp draws the others. */
    static final Set<String> NO_DEBUG_VIEWS = Set.of("anyhit", "bounces", "sharc", "raw_specular", "rain");

    /**
     * What starts otherwise on a phone, where the pack's default is too heavy to play with: with these it starts at the
     * Medium level (gui.QualityPreset; a test checks it).
     */
    private static final Map<String, String> ON_A_PHONE = Map.of(
        "volumetric_light_mode", PipelineSettings.VOLUMETRIC_LIGHT_OFF,
        "enable_parallax", "render_pipeline.false",
        "water_god_rays", "0.0");

    private FluxSettings() {
    }

    /** Whether Flux does not read this setting of the ray tracing module or its pack. */
    public static boolean leavesOut(String attribute) {
        if (attribute == null || !attribute.startsWith(RAY_TRACING)) {
            return false;
        }
        String name = attribute.substring(RAY_TRACING.length());
        return NOT_THERE.contains(name) || OF_THE_MODULE.contains(name);
    }

    /** Whether Flux has nothing to show for this debug view. */
    static boolean hasNoView(String view) {
        return NO_DEBUG_VIEWS.contains(view);
    }

    /** Whether Flux draws volumetric clouds: once it reads their settings. */
    static boolean hasVolumetricClouds() {
        return !NOT_THERE.contains("volumetric_cloud_view_steps");
    }

    /** The default a phone has in place of the pack's for this setting; null for the pack's, and on any other GPU. */
    public static String phoneDefault(String attribute) {
        return attribute == null || !attribute.startsWith(RAY_TRACING) || !Pipeline.host.phone() ? null
            : ON_A_PHONE.get(attribute.substring(RAY_TRACING.length()));
    }
}
