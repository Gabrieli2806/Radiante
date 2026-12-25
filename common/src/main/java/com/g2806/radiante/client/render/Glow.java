package com.g2806.radiante.client.render;

/**
 * How brightly things that glow on their own are traced, in one place and on one scale: the light level they read
 * as, 0 to 15, as vanilla gives blocks. Blocks get their glow from their emission maps (see EmissionTiles); these
 * are for what has no emission map of its own - lava's surface, far terrain, glowing entities and effects.
 *
 * The value is added to a surface as its texture colour times this, so a level 15 glow keeps the texture's colour
 * rather than burning to white. Effects that are brighter than any block (a beacon beam, lightning) are given as
 * multiples of a level 15 block.
 */
public final class Glow {

    /** A level 15 source's glow: lava at this reads as the molten orange of Bedrock RTX. */
    public static final float FULL = 2.0f;

    /** The glow of a light level, 0 to 15. */
    public static float ofLevel(float level) {
        return FULL * level / 15.0f;
    }

    public static final float LAVA = ofLevel(15);
    /** Enderman, spider and phantom eyes: bright enough to read in the dark, dim enough to stay purple or red. */
    public static final float MOB_EYES = ofLevel(4);
    public static final float NAME_TAG = ofLevel(8);
    public static final float GLOW_ITEM_FRAME = ofLevel(11);
    /** The core of an end crystal, as it is seen: its light is a point light's (BedrockPointLights.emitCrystal). */
    public static final float END_CRYSTAL = ofLevel(6);
    /** The beam from an end crystal, to the dragon or to where it points. Only seen, as a beacon's. */
    public static final float END_CRYSTAL_BEAM = ofLevel(9);
    /** Debug gizmos and outlines drawn over the world. */
    public static final float GIZMO = ofLevel(15);
    /** The swirling shell of a charged creeper. */
    public static final float ENERGY_SWIRL = ofLevel(9);

    /** A wither's armour shell: an effect, brighter than any block. */
    public static final float WITHER_ARMOR = FULL * 2.0f;
    /** Bright enough to stand out at night. It is only seen (RenderTypeInfo.emission): the beacon block lights around. */
    public static final float BEACON_BEAM = FULL * 1.5f;
    /** Seen as a white-hot streak, and lighting only the land close by: at ten times a block it lit everything around
     *  it near white by night, the eye being opened up for the dark; radiante-pt's flash (LightningFlash) lights the
     *  rest of the landscape in cold blue. */
    public static final float LIGHTNING = FULL * 2.5f;

    /** How far a text display's own brightness has to be over the light around it to show, and the most it glows. */
    private static final int TEXT_MIN_EXCESS = 5;
    private static final int TEXT_MAX_LEVEL = 3;

    /**
     * The glow of a text display given a brightness of its own: low, to be read in the dark without lighting the room.
     * In daylight full brightness is what everything around has, so there it is left to the sun and the shadows.
     *
     * @param own        the block light the text was given
     * @param blockLight the block light where it is
     * @param daylight   the sky light where it is, less what the hour and the weather take
     */
    public static float ofText(int own, int blockLight, int daylight) {
        int excess = own - Math.max(blockLight, daylight);
        // One level at a time: one that moves into the shade would light up all at once.
        return ofLevel(Math.clamp(excess - TEXT_MIN_EXCESS + 1, 0, TEXT_MAX_LEVEL));
    }

    /**
     * The glow of a model's element with a "light_emission", 0 to 15: a mark, less the level from 0 to 1, that the
     * shaders show as bright as a lamp is on the screen, by day and by night (vptModelGlow). As a fixed glow it was
     * many times over white in the dark: a hat's crystals lost their colour, and a headlight a few pixels wide jumped
     * in size from frame to frame, more than an upscaler could steady. Seen only; its light is ModelLights'.
     */
    public static float ofModel(int lightEmission) {
        return MODEL_MARK - Math.clamp(lightEmission / 15.0f, 0.0f, 1.0f);
    }

    private static final float MODEL_MARK = -100.0f;

    /**
     * Not a glow to speak of: marks a face whose texture is animated. Where such a face glows (fire), DLSS is to forget
     * the last pictures of it (default.rchit); a lamp's still texture keeps them, or its edges are never smoothed.
     */
    public static final float ANIMATED = 1.0e-5f;

    /**
     * Not a glow: marks what is shown in its own colours, neither lit nor lighting anything (vptOwnColours,
     * default.rchit). Written as it is, past every setting that scales a glow.
     */
    public static final float OWN_COLOURS = -1000.0f;

    private Glow() {
    }
}
