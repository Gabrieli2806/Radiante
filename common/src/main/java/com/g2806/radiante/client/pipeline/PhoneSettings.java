package com.g2806.radiante.client.pipeline;

import com.g2806.radiante.client.render.RadianteRenderer;
import java.util.Set;

/**
 * The settings of Radiante PT that do nothing on a phone, whose frame is traced by passes of its own
 * (docs/dev/android.md). The settings screen leaves them out there, and says why under Advanced.
 */
public final class PhoneSettings {

    private static final String RAY_TRACING = "render_pipeline.module.ray_tracing.attribute.";

    /** By the last part of their names. check_shaders.py --ray-query reads the list out of the shaders and compares. */
    static final Set<String> NOT_THERE = Set.of(
        // Air and water: no haze over far land, no light shafts of its own under water, no ripples round what swims.
        "aerial_perspective", "aerial_perspective_start", "volumetric_light_samples", "froxel_fog", "water_god_rays",
        "water_light_depth", "water_ripples", "water_scattering", "bedrock_caustics", "bedrock_medium_clamp",
        // Volumetric clouds, which are not offered there.
        "capture_volumetric_cloud_indirect", "indirect_volumetric_cloud_ambient_steps",
        "indirect_volumetric_cloud_light_steps", "indirect_volumetric_cloud_reflection_max_roughness",
        "indirect_volumetric_cloud_view_steps", "volumetric_cloud_ambient_steps", "volumetric_cloud_ambient_strength",
        "volumetric_cloud_base_scale", "volumetric_cloud_bottom_height", "volumetric_cloud_cast_shadow",
        "volumetric_cloud_clear_amount", "volumetric_cloud_coverage", "volumetric_cloud_density",
        "volumetric_cloud_detail_scale", "volumetric_cloud_light_steps", "volumetric_cloud_powder_strength",
        "volumetric_cloud_shadow_softness", "volumetric_cloud_top_height", "volumetric_cloud_view_steps",
        "volumetric_cloud_weather_scale",
        // Surfaces: no parallax, and mirrors and metal by rules of their own.
        "enable_parallax", "parallax_depth", "pbr_sampling_mode", "mirror_max_roughness", "bedrock_fresnel",
        "bedrock_shadow_tint", "bedrock_glass_tint",
        // How the PC shares out its rays and what its denoisers ask for.
        "num_ray_bounces", "mirror_extra_bounces", "cache_deep_bounces", "hand_samples", "restir", "restir_gi",
        "transparent_checkerboard", "transparent_split_mode", "nrd_signals");

    private PhoneSettings() {
    }

    /** Whether this setting of the shader pack changes nothing on the GPU in use. */
    public static boolean doesNothing(String attribute) {
        return attribute != null && RadianteRenderer.tracesWithRayQueriesOnly()
            && attribute.startsWith(RAY_TRACING) && NOT_THERE.contains(attribute.substring(RAY_TRACING.length()));
    }
}
