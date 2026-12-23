package com.g2806.radiante.client.render;

import com.g2806.radiante.client.pipeline.PipelineSettings;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The lights Bedrock RTX adds of its own for a few small light blocks, on top of the glow of their textures: torches,
 * redstone torches, lanterns, soul lanterns and end rods, each a small sphere of light at its flame. Every other light
 * block lights the world through its glow alone. All of it is as Bedrock's light list holds it while the game runs
 * (calibrated to Bedrock RTX): where the light sits in the block, its colour, a strength of 2 / 25.5 for all of
 * them, and a radius of 0.23 for lanterns, 0.115 for the rest. The soul torch has none there.
 *
 * <p>They exist while Bedrock's glow is cast, the default (ChunkManager writes them when Bedrock's glow is cast, see
 * PipelineSettings.castsBedrockGlow); without that glow every glowing block's texture lights the world.
 *
 * <p>An enabled Bedrock pack with Vibrant Visuals local lighting (converted by BedrockLocalLighting) gives these
 * lights its own colours, and adds a point light to the other blocks it lists as one (candles, amethyst), at the
 * strength of the block's light level; see {@link #reloadPackLightsIfNeeded}.
 */
final class BedrockPointLights {

    /**
     * A light's strength: 2 of 255 in Bedrock's light list, over 25.5. (The 0.3 its shader was taken to apply on top
     * is not there: side by side with Bedrock RTX, a torch lit the wall it hangs on about a third as brightly in
     * daylight, and a room lit by torches alone stayed at the eye's darkest limit, two to five times darker.)
     */
    static final float STRENGTH = 2.0f / 25.5f * 11.0f;

    /**
     * The strength each light is written with, and the held one's (HeldLight): STRENGTH and the share the glowing
     * texels of the flame were measured to add. Those no longer light the world where a point light does (they made
     * the light around a torch set down grainy, see ChunkBuildData::buildLights), so placed and held are one light.
     */
    static final float CAST_STRENGTH = STRENGTH * 1.08f;

    /*
     * Not Bedrock's: a torch set down lit a dark room about a quarter as much as the same torch held in the hand
     * (HeldLight), so walking in with one and putting it down made the room go dark. The 7 is the middle between the
     * two as they were (the held torch then lit a stone floor a third brighter than the 6 this had), and a held
     * point light block now casts this very light (HeldLight.pointLightOf).
     */
    private static final float RADIUS = 0.115f;
    private static final float LANTERN_RADIUS = 0.23f;

    private BedrockPointLights() {
    }

    /** Writes the light Bedrock gives this block, if any, at the block whose corner is (x, y, z). */
    static void emit(BlockState state, float x, float y, float z, PBRVertexWriter writer) {
        long previous = writer.emissionTint();
        writer.emissionTint(BlockEmissionControls.forBlock(state.getBlock()).packed());
        try {
            emitScaled(state, x, y, z, writer);
        } finally {
            writer.emissionTint(previous);
        }
    }

    private static void emitScaled(BlockState state, float x, float y, float z, PBRVertexWriter writer) {
        Block block = state.getBlock();
        int[] rgb = colourOf(block);
        if (rgb != null) {
            boolean lit = !state.hasProperty(RedstoneTorchBlock.LIT) || state.getValue(RedstoneTorchBlock.LIT);
            if (!lit) {
                return;
            }
            if (state.hasProperty(WallTorchBlock.FACING) && !(block instanceof LanternBlock)) {
                wallTorch(state, x, y, z, rgb[0], rgb[1], rgb[2], writer);
            } else if (block instanceof LanternBlock) {
                float height = state.getValue(LanternBlock.HANGING) ? 0.35f : 0.198f;
                writer.pointLight(x + 0.5f, y + height, z + 0.5f, rgb[0], rgb[1], rgb[2], CAST_STRENGTH, LANTERN_RADIUS);
            } else if (block == Blocks.BEACON) {
                writer.pointLight(x + 0.5f, y + 0.5f, z + 0.5f, rgb[0], rgb[1], rgb[2], CAST_STRENGTH, LANTERN_RADIUS);
            } else if (block == Blocks.END_ROD) {
                writer.pointLight(x + 0.5f, y + 0.5f, z + 0.5f, rgb[0], rgb[1], rgb[2], CAST_STRENGTH, RADIUS);
            } else {
                writer.pointLight(x + 0.5f, y + 0.561f, z + 0.5f, rgb[0], rgb[1], rgb[2], CAST_STRENGTH, RADIUS);
            }
        } else if (isFlame(block)) {
            // Not Bedrock's: fire, soul fire and campfires lit what is around them only through the glow of their
            // sprites, which the Nether's glow scale dims, so a flame next to lava looked dull and lit nothing. A warm
            // (cyan for the soul ones) light of its own, at the heart of the flame.
            if (state.hasProperty(net.minecraft.world.level.block.CampfireBlock.LIT)
                && !state.getValue(net.minecraft.world.level.block.CampfireBlock.LIT)) {
                return;
            }
            boolean soul = block == Blocks.SOUL_FIRE || block == Blocks.SOUL_CAMPFIRE;
            boolean campfire = block == Blocks.CAMPFIRE || block == Blocks.SOUL_CAMPFIRE;
            int[] flame = packColourOr(block, soul ? 0 : 255, soul ? 230 : 120, soul ? 255 : 40);
            writer.pointLight(x + 0.5f, y + (campfire ? 0.45f : 0.35f), z + 0.5f, flame[0], flame[1], flame[2],
                CAST_STRENGTH * FLAME_STRENGTH * (campfire ? 1.2f : 1.0f), FLAME_RADIUS);
        } else if (isBerryVine(state)) {
            // Not Bedrock's: the berries of a glow berry vine are level 14 in vanilla and a pack lights only their few
            // texels, so a lush cave of them was dark. Each berried block gives a warm, soft light of its own.
            int[] berry = packColourOr(block, 255, 170, 70);
            writer.pointLight(x + 0.5f, y + 0.4f, z + 0.5f, berry[0], berry[1], berry[2], CAST_STRENGTH * BERRY_STRENGTH,
                LANTERN_RADIUS);
        } else if (block == Blocks.LIGHT) {
            // Not Bedrock's: the invisible light block of map makers draws nothing, so nothing of it glowed and it lit
            // nothing at all. A plain white light at its middle, as strong as a torch's at its level.
            int level = state.getValue(net.minecraft.world.level.block.LightBlock.LEVEL);
            if (level > 0) {
                int[] white = packColourOr(block, 255, 244, 228);
                writer.pointLight(x + 0.5f, y + 0.5f, z + 0.5f, white[0], white[1], white[2],
                    CAST_STRENGTH * level / TORCH_LEVEL, LANTERN_RADIUS);
            }
        } else if (isCandle(block)) {
            // Not Bedrock's without a pack: a candle lit only through the few glowing texels of its flame, which the
            // search for lights rarely picked, so a room of candles stayed dark. A light at each wick (packPointLight),
            // warm, as a pack's local lighting would give it.
            packPointLight(state, packColourOr(block, 255, 165, 85), x, y, z, writer);
        } else if (block == Blocks.GLOW_LICHEN) {
            // Not Bedrock's: glow lichen lit a cave only by the glowing texels of its sprite, at a low level so a wall
            // covered in it did not light up like a room of torches, and caves of it stayed dark. A soft aqua light
            // of its own, a little out from the faces it grows on, weaker than a berried vine's.
            float ox = 0.0f;
            float oy = 0.0f;
            float oz = 0.0f;
            int faces = 0;
            for (Direction face : Direction.values()) {
                if (net.minecraft.world.level.block.MultifaceBlock.hasFace(state, face)) {
                    ox += face.getStepX();
                    oy += face.getStepY();
                    oz += face.getStepZ();
                    faces++;
                }
            }
            float towardFaces = faces > 0 ? LICHEN_OFFSET / faces : 0.0f;
            int[] lichen = packColourOr(block, 140, 230, 195);
            writer.pointLight(x + 0.5f + ox * towardFaces, y + 0.5f + oy * towardFaces, z + 0.5f + oz * towardFaces,
                lichen[0], lichen[1], lichen[2], CAST_STRENGTH * BERRY_STRENGTH * LICHEN_SHARE, LANTERN_RADIUS);
        } else if (block == Blocks.FIREFLY_BUSH) {
            // Not Bedrock's: the bush glows only in a few specks and lit nothing around it. A soft, greenish-yellow
            // light of its own, a quarter of what a berried vine gives.
            int[] bush = packColourOr(block, 215, 255, 120);
            writer.pointLight(x + 0.5f, y + 0.4f, z + 0.5f, bush[0], bush[1], bush[2],
                CAST_STRENGTH * BERRY_STRENGTH * 0.25f, LANTERN_RADIUS);
        } else {
            PackLight added = packLights.get(block);
            if (added != null && added.point()) {
                packPointLight(state, added.rgb(), x, y, z, writer);
            }
        }
    }

    /** The same source as the placed block, once for a dropped stack rather than for each visual copy. */
    static void emitItem(Block block, float x, float y, float z, PBRVertexWriter writer) {
        int[] rgb = colourOf(block);
        if (rgb != null) {
            long previous = writer.emissionTint();
            writer.emissionTint(BlockEmissionControls.forBlock(block).packed());
            try {
                float radius = block instanceof LanternBlock || block == Blocks.BEACON ? LANTERN_RADIUS : RADIUS;
                writer.pointLight(x, y, z, rgb[0], rgb[1], rgb[2], CAST_STRENGTH, radius);
            } finally {
                writer.emissionTint(previous);
            }
        }
    }

    /**
     * The light of a burning entity's flames, a quarter on each side of the body, just outside the flames: one light at
     * its middle would be shut in by the body itself. Low down, as a fire lights from below.
     */
    static void emitBurning(org.joml.Matrix4fc pose, float width, float height, PBRVertexWriter writer) {
        int[] rgb = packColourOr(Blocks.FIRE, 255, 120, 40);
        float out = width * 0.5f + FLAME_RADIUS;
        float y = Math.min(height * 0.3f, 0.6f);
        long previous = writer.emissionTint();
        writer.emissionTint(BlockEmissionControls.forBlock(Blocks.FIRE).packed());
        try {
            org.joml.Vector3f at = new org.joml.Vector3f();
            for (int side = 0; side < 4; side++) {
                float x = side == 1 ? out : side == 3 ? -out : 0.0f;
                float z = side == 0 ? out : side == 2 ? -out : 0.0f;
                pose.transformPosition(x, y, z, at);
                writer.pointLight(at.x, at.y, at.z, rgb[0], rgb[1], rgb[2], CAST_STRENGTH * FLAME_STRENGTH * BURNING_SHARE * 0.25f,
                    FLAME_RADIUS);
            }
        } finally {
            writer.emissionTint(previous);
        }
    }

    /** The light of an end crystal, at the middle of its core. */
    static void emitCrystal(org.joml.Matrix4fc core, PBRVertexWriter writer) {
        writer.pointLight(core.m30(), core.m31(), core.m32(), 205, 120, 255, CAST_STRENGTH * CRYSTAL_STRENGTH,
            CRYSTAL_RADIUS);
    }

    /**
     * The point light this block has set down, for the same block held in the hand (HeldLight): its colour (0..255)
     * and its share of CAST_STRENGTH, or null when it has none. The torches, lanterns and end rods, and the flame of
     * a campfire, which held lit by its light level alone and came out about twice as bright as set down.
     */
    static float[] heldPointLight(Block block) {
        int[] rgb = colourOf(block);
        if (rgb != null) {
            return new float[] {rgb[0], rgb[1], rgb[2], 1.0f};
        }
        if (block == Blocks.CAMPFIRE || block == Blocks.SOUL_CAMPFIRE) {
            boolean soul = block == Blocks.SOUL_CAMPFIRE;
            int[] flame = packColourOr(block, soul ? 0 : 255, soul ? 230 : 120, soul ? 255 : 40);
            // Set down, the logs around the flame take about a third of its light (measured, as HeldLight's glow).
            return new float[] {flame[0], flame[1], flame[2], FLAME_STRENGTH * 1.2f * 0.66f};
        }
        return null;
    }

    // ---- an enabled Bedrock pack's local lighting

    /** Written into converted Bedrock packs (BedrockLocalLighting.PATH). */
    private static final net.minecraft.resources.Identifier PACK_LIGHTS =
        net.minecraft.resources.Identifier.fromNamespaceAndPath("radiante", "bedrock_local_lighting.json");

    /** A block's light in a pack: its colour, scaled up to full brightness, and whether it is a point light. */
    private record PackLight(int[] rgb, boolean point) {
    }

    /** The enabled packs' lights by block; empty without such a pack. Read by the chunk builders. */
    private static volatile java.util.Map<Block, PackLight> packLights = java.util.Map.of();
    private static Object packLightsLoadedFor;
    /**
     * Items that light the world while held in an enabled pack (a shield with a torch fixed to it, see
     * BedrockAttachables), with the colour of their glowing texels, scaled to full brightness. Read by HeldLight.
     */
    private static volatile java.util.Map<net.minecraft.world.item.Item, int[]> packHeld = java.util.Map.of();

    /** The colour an enabled pack gives this item as a light in the hand, or null. */
    static int[] packHeldColour(net.minecraft.world.item.Item item) {
        return packHeld.get(item);
    }

    /**
     * Reads the local lighting of the enabled Bedrock packs, once per resource reload (each one rebuilds the block
     * atlas), the topmost pack winning for a block both list. Call on the render thread before the chunks are marked
     * for a rebuild after a reload (EmissionTiles.registerIfNeeded), so they are rebuilt with these colours.
     */
    static void reloadPackLightsIfNeeded(net.minecraft.client.Minecraft minecraft) {
        net.minecraft.client.renderer.texture.TextureAtlas atlas =
            minecraft.getAtlasManager().getAtlasOrThrow(net.minecraft.data.AtlasIds.BLOCKS);
        Object key = TextureTracker.gpuTextureOrNull(atlas);
        if (key == null || key == packLightsLoadedFor) {
            return;
        }
        packLightsLoadedFor = key;
        java.util.Map<Block, PackLight> lights = new java.util.IdentityHashMap<>();
        java.util.Map<net.minecraft.world.item.Item, int[]> held = new java.util.IdentityHashMap<>();
        int unknown = 0;
        // Bottom pack first, so the ones above override it.
        for (net.minecraft.server.packs.resources.Resource resource
            : minecraft.getResourceManager().getResourceStack(PACK_LIGHTS)) {
            try (java.io.Reader reader = resource.openAsReader()) {
                com.google.gson.JsonObject root = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
                com.google.gson.JsonObject blocks = root.getAsJsonObject("blocks");
                if (root.has("held")) {
                    for (java.util.Map.Entry<String, com.google.gson.JsonElement> entry
                        : root.getAsJsonObject("held").entrySet()) {
                        net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(entry.getKey());
                        java.util.Optional<net.minecraft.world.item.Item> item = id == null ? java.util.Optional.empty()
                            : net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id);
                        int[] rgb = fullBrightness(entry.getValue().getAsJsonArray());
                        if (item.isPresent() && rgb != null) {
                            held.put(item.get(), rgb);
                        }
                    }
                }
                for (java.util.Map.Entry<String, com.google.gson.JsonElement> entry : blocks.entrySet()) {
                    net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(entry.getKey());
                    java.util.Optional<Block> block = id == null ? java.util.Optional.empty()
                        : net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(id);
                    int[] rgb = fullBrightness(entry.getValue().getAsJsonObject().getAsJsonArray("color"));
                    if (block.isEmpty() || block.get() == Blocks.AIR || rgb == null) {
                        unknown++;
                        continue;
                    }
                    boolean point = "point_light".equals(entry.getValue().getAsJsonObject().get("type").getAsString());
                    lights.put(block.get(), new PackLight(rgb, point));
                }
                RadianteRenderer.LOGGER.info("Using the local lighting of {} for {} blocks", resource.sourcePackId(),
                    blocks.size());
            } catch (Exception e) {
                RadianteRenderer.LOGGER.warn("Could not read the local lighting of {}", resource.sourcePackId(), e);
            }
        }
        packHeld = held;
        if (lights.isEmpty() && packLights.isEmpty()) {
            return;
        }
        if (unknown > 0) {
            // A Bedrock-only block (an add-on's own, Education Edition's coloured torches) has no Java counterpart.
            RadianteRenderer.LOGGER.info("{} local lighting entries name no Java block and are ignored", unknown);
        }
        packLights = lights;
        COLOURS.clear();
        ChunkManager.markAllDirty();
    }

    /**
     * Bedrock's colour with its hue and saturation, at full brightness: these lights take their strength from
     * Radiante's own calibration (or the block's light level), and a pack's dark colour (a lantern's #301d0f) would
     * otherwise leave the light nearly off.
     */
    private static int[] fullBrightness(com.google.gson.JsonArray colour) {
        if (colour == null || colour.size() < 3) {
            return null;
        }
        int r = colour.get(0).getAsInt();
        int g = colour.get(1).getAsInt();
        int b = colour.get(2).getAsInt();
        int max = Math.max(r, Math.max(g, b));
        if (max <= 0) {
            return null;
        }
        return new int[] {r * 255 / max, g * 255 / max, b * 255 / max};
    }

    /** The pack's colour for this block when it lists one, the given colour otherwise. */
    private static int[] packColourOr(Block block, int r, int g, int b) {
        PackLight light = packLights.get(block);
        return light != null ? light.rgb() : new int[] {r, g, b};
    }

    /** Light level of a torch: a block a pack lights as a point light gets this light's strength at that level. */
    private static final float TORCH_LEVEL = 14.0f;

    /**
     * Where a lit candle's flames are, per candle count (vanilla's flame particles): each one gets its share of the
     * block's light, so a cluster of four is lit from its four wicks.
     */
    private static final float[][][] CANDLE_FLAMES = {
        {{0.5f, 0.5f, 0.5f}},
        {{0.375f, 0.44f, 0.5f}, {0.625f, 0.5f, 0.44f}},
        {{0.5f, 0.313f, 0.625f}, {0.375f, 0.44f, 0.5f}, {0.56f, 0.5f, 0.44f}},
        {{0.44f, 0.313f, 0.56f}, {0.625f, 0.44f, 0.56f}, {0.375f, 0.44f, 0.375f}, {0.56f, 0.5f, 0.375f}},
    };

    /**
     * A point light a pack's local lighting asks for at a block that has none of its own here: candles at their
     * flames, anything else at its middle; as strong as a torch's at the block's light level, and nothing while the
     * block gives no light (an unlit candle).
     */
    private static void packPointLight(BlockState state, int[] rgb, float x, float y, float z, PBRVertexWriter writer) {
        int level = state.getLightEmission();
        if (level <= 0) {
            return;
        }
        float strength = CAST_STRENGTH * level / TORCH_LEVEL;
        Block block = state.getBlock();
        if (block instanceof net.minecraft.world.level.block.CandleBlock) {
            int candles = Math.clamp(state.getValue(net.minecraft.world.level.block.CandleBlock.CANDLES), 1, 4);
            float[][] flames = CANDLE_FLAMES[candles - 1];
            for (float[] flame : flames) {
                writer.pointLight(x + flame[0], y + flame[1], z + flame[2], rgb[0], rgb[1], rgb[2],
                    strength / flames.length, RADIUS);
            }
        } else if (block instanceof net.minecraft.world.level.block.CandleCakeBlock) {
            writer.pointLight(x + 0.5f, y + 0.95f, z + 0.5f, rgb[0], rgb[1], rgb[2], strength, RADIUS);
        } else {
            writer.pointLight(x + 0.5f, y + 0.5f, z + 0.5f, rgb[0], rgb[1], rgb[2], strength, LANTERN_RADIUS);
        }
    }

    /**
     * The colour (0..255) of the light this block has, or null. Shared with HeldLight, which gives the same item in
     * the hand this very light, so a torch lights a cave alike held or set down.
     */
    static int[] colourOf(Block block) {
        // Asked for every block of every chunk built: worked out once per block.
        return COLOURS.computeIfAbsent(block, BedrockPointLights::colourFor).orElse(null);
    }

    private static final java.util.Map<Block, java.util.Optional<int[]>> COLOURS =
        java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>());

    private static java.util.Optional<int[]> colourFor(Block block) {
        int[] own = colourOf0(block);
        // An enabled pack's local lighting recolours the lights this block has; it adds none here (packPointLight
        // does, apart from the held light, which keeps a candle as dim in the hand as it was).
        PackLight pack = own == null ? null : packLights.get(block);
        return java.util.Optional.ofNullable(pack != null ? pack.rgb() : own);
    }

    private static int[] colourOf0(Block block) {
        // The beacon too: its core's glowing texels as light list candidates were tiny, bright sources that the ground
        // far around picked one pixel in many, which left it grainy. One point light at the core lights it cleanly.
        if (block == Blocks.BEACON) {
            return new int[] {200, 255, 255};
        }
        if (block == Blocks.END_ROD) {
            return new int[] {255, 255, 255};
        }
        // Every torch and lantern, by its kind rather than a list of blocks: the copper torch and the copper lanterns
        // (all their weathered and waxed forms) were left out and lit only by their flame, which the light list no
        // longer takes for blocks with a point light, so some torches cast nothing. Not Bedrock's for the soul and
        // copper ones, which have no light of their own there.
        if (!(block instanceof net.minecraft.world.level.block.BaseTorchBlock) && !(block instanceof LanternBlock)) {
            return null;
        }
        String name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath();
        if (name.contains("redstone")) {
            return new int[] {255, 51, 25};
        }
        if (name.contains("soul")) {
            return new int[] {0, 255, 255};
        }
        if (name.contains("copper")) {
            return new int[] {120, 255, 140};
        }
        return new int[] {255, 127, 76};
    }
    /** How much of a torch's strength a glow berry vine gives: gentle, there are many of them. */
    private static final float BERRY_STRENGTH = 0.6f;
    /** How much of a berried vine's light a block of glow lichen gives, and how far towards its faces it sits. */
    // In a cave lit by nothing else the eye opens until the lichen's light fills it: at a third of a vine's, a
    // tunnel lined with it looked lit by day. Natural caves hold it in scattered patches, though, and at 0.05 they
    // stayed black but for the lichen itself; at this they get a dim green half-light, enough to make out the way.
    private static final float LICHEN_SHARE = 0.2f;
    private static final float LICHEN_OFFSET = 0.3f;

    /** A flame's share of a torch's strength, and its radius: fire is a bigger, lower flame than a torch's. */
    private static final float FLAME_STRENGTH = 0.9f;
    private static final float FLAME_RADIUS = 0.2f;
    /**
     * The light of all a burning entity's flames, against a fire block's: the body hides most of them from any one
     * place, and at a fire block's own strength a mob in flames lit nothing around it at night.
     */
    private static final float BURNING_SHARE = 2.0f;

    /**
     * An end crystal's light, against a torch's, and its radius: shadow rays end 1.7 radii from the middle
     * (block_light.glsl), clear of the core however it turns, and the frames round it still cast their shadows.
     */
    private static final float CRYSTAL_STRENGTH = 2.6f;
    private static final float CRYSTAL_RADIUS = 0.3f;

    private static boolean isFlame(Block block) {
        return block == Blocks.FIRE || block == Blocks.SOUL_FIRE || block == Blocks.CAMPFIRE
            || block == Blocks.SOUL_CAMPFIRE;
    }

    private static boolean isCandle(Block block) {
        return block instanceof net.minecraft.world.level.block.CandleBlock
            || block instanceof net.minecraft.world.level.block.CandleCakeBlock;
    }

    private static boolean isBerryVine(BlockState state) {
        Block block = state.getBlock();
        return (block == Blocks.CAVE_VINES || block == Blocks.CAVE_VINES_PLANT) && state.getValue(CaveVines.BERRIES);
    }

    /** Whether the block has one of these lights, in some state. */
    static boolean hasLight(Block block) {
        if (block == Blocks.CAVE_VINES || block == Blocks.CAVE_VINES_PLANT || block == Blocks.FIREFLY_BUSH
            || block == Blocks.GLOW_LICHEN
            || block == Blocks.LIGHT || isCandle(block) || isFlame(block) || colourOf(block) != null) {
            return true;
        }
        PackLight pack = packLights.get(block);
        return pack != null && pack.point();
    }

    /** A torch on a wall: its flame higher, and a little towards the wall it hangs on. */
    private static void wallTorch(BlockState state, float x, float y, float z, int r, int g, int b,
        PBRVertexWriter writer) {
        Direction facing = state.getValue(WallTorchBlock.FACING);
        writer.pointLight(x + 0.5f - facing.getStepX() * 0.273f, y + 0.774f, z + 0.5f - facing.getStepZ() * 0.273f,
            r, g, b, CAST_STRENGTH, RADIUS);
    }
}
