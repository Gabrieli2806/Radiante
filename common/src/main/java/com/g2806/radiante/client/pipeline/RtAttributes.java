package com.g2806.radiante.client.pipeline;

/**
 * The names of the ray tracing module's attributes the mod reads or sets by name: the shader pack's switches and
 * values, for {@link Pipeline#setShaderPackToggle}, {@link Pipeline#getShaderPackValue} and their kin. The cloud mode
 * and volumetric fog, which have setters of their own, are named in {@link Pipeline} with them, as are the upscalers'
 * attributes. {@code AdvancedOptions} takes every attribute named here or there as one the settings already have a row
 * for, and leaves it out of Advanced.
 */
public final class RtAttributes {

    private RtAttributes() {
    }

    /** Flux: soft light worked out for every pixel, rather than for one in four. */
    public static final String FLUX_FULL_LIGHT_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.flux_full_light";
    /** Flux: rays into the open per piece of soft light. */
    public static final String FLUX_GATHER_RAYS_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.flux_gather_rays";
    /** Flux: faces of the world whose light is worked out again each frame, in thousands (1024). */
    public static final String FLUX_CACHE_UPDATES_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.flux_cache_updates";
    /** Flux: the sun's shadows in reflections traced at the reflection's own point. */
    public static final String FLUX_SHARP_REFLECTIONS_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.flux_sharp_reflections";
    /**
     * Flux hands its light over as traced, for Ray Reconstruction to clean. Not a setting: every build sends whether
     * that is what the pipeline does (PipelineBuild.valueForBuild).
     */
    public static final String FLUX_RAW_LIGHT_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.flux_raw_light";
    public static final String MOTION_BLUR_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.post_enable_motion_blur";
    /**
     * Water Foam &amp; Mist (WaterRapids): off in radiante-pt, whose water stays as Minecraft's; a pack such as Aether
     * turns it on by default. An attribute of the pack rather than a game option so that a pack can.
     */
    public static final String WATER_FOAM_ATTRIBUTE = "render_pipeline.module.ray_tracing.attribute.water_foam";
    public static final String DOF_AUTO_FOCUS_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.post_dof_auto_focus";
    public static final String DEPTH_OF_FIELD_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.post_enable_dof";
    /** Learned per-cell importance grid (NEE-AT) for block lights (needs block light sampling). */
    public static final String ADAPTIVE_LIGHT_GRID_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.adaptive_light_grid";
    /** Bedrock packs' MER maps read as authored instead of through their LabPBR conversion. */
    public static final String BEDROCK_MATERIALS_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.bedrock_materials";
    /**
     * Vanilla's fixed face shading kept in the colour of block faces (tops full, sides 0.8 and 0.6, bottoms half).
     * Vanilla darkens faces that way for want of real light; traced light shades them already, and with it kept a
     * ceiling showed a fifth of its colour (the half is applied before the colour is decoded), as a different
     * material from the same block's top. Bedrock RTX has no such shading.
     */
    public static final String FACE_SHADING_ATTRIBUTE = "render_pipeline.module.ray_tracing.attribute.face_shading";
    /** Glass blocks without the frame vanilla draws around each one, so neighbours join into one sheet. */
    public static final String SEAMLESS_GLASS_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.seamless_glass";
    /** Volumetric clouds shade the ground under them (only with Volumetric clouds). */
    public static final String CLOUD_SHADOWS_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.volumetric_cloud_cast_shadow";
    /**
     * Leaves, grass, flowers, vines and water plants sway in the wind (util/wind.glsl). Switching it remeshes the
     * world: sections carry their wind codes only while it is on, so with it off nothing is moved and nothing is refit.
     */
    /** Heat Haze: the air over lava and fire bends what is seen through it (HotAir). */
    public static final String SUN_DUST_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.sun_dust";
    public static final String HEAT_HAZE_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.post_heat_haze";
    public static final String WIND_ATTRIBUTE = "render_pipeline.module.ray_tracing.attribute.wind";
    /** Pixel Rain: puddles, rain rings, wetness and splashes in pixels of a sixteenth of a block. */
    /** How far the wind moves foliage, 1 as designed; live, without remeshing. */
    public static final String WIND_STRENGTH_ATTRIBUTE = "render_pipeline.module.ray_tracing.attribute.wind_strength";

    /** Carved (parallax) surfaces of resource packs with height maps. */
    public static final String PARALLAX_ATTRIBUTE = "render_pipeline.module.ray_tracing.attribute.enable_parallax";
    public static final String BEDROCK_ATMOSPHERE_ATTRIBUTE =
        "render_pipeline.module.ray_tracing.attribute.bedrock_atmosphere";
}
