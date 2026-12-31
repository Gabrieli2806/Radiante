package com.g2806.radiante.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * {@code /radiante showcase blocks}: every block of the game laid out on a floor, one per spot with air around it,
 * grouped as the creative inventory groups them (building, coloured, natural, functional, redstone) and the blocks
 * no tab lists last. For checking how each block looks under the renderer and a resource pack.
 *
 * <p>Rows run east from the player, a category after the other going south, each started by a sign. Each block gets
 * what it needs to stay where it is: a wild flower its grass, a wall torch its wall, a door its other half, water and
 * ice a glass edge. Put on bare stone, leaves withered, plants fell off as items at the first change beside them, and
 * ice melted and washed its neighbours away.
 */
final class BlockGallery {

    private static final int PER_ROW = 24;
    private static final int PITCH = 4;
    private static final int HEIGHT = 6;
    /** What a block may stand on, the plain floor first. */
    private static final List<Block> SOILS = List.of(Blocks.SMOOTH_STONE, Blocks.GRASS_BLOCK, Blocks.SAND, Blocks.PODZOL,
        Blocks.FARMLAND, Blocks.CLAY, Blocks.SOUL_SAND, Blocks.CRIMSON_NYLIUM, Blocks.END_STONE, Blocks.WATER);

    /** What a block may hang at or lean on: a wall, a trunk for cocoa, a piston's body for its head. */
    private static final List<BlockState> BACKS = List.of(Blocks.SMOOTH_STONE.defaultBlockState(),
        Blocks.JUNGLE_LOG.defaultBlockState(),
        Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.EXTENDED, true));

    // By id: the CreativeModeTabs constants are private in vanilla (only Fabric's access widener opens them).
    private static final List<ResourceKey<CreativeModeTab>> TABS = List.of(tab("building_blocks"),
        tab("colored_blocks"), tab("natural_blocks"), tab("functional_blocks"), tab("redstone_blocks"));

    private static ResourceKey<CreativeModeTab> tab(String name) {
        return ResourceKey.create(net.minecraft.core.registries.Registries.CREATIVE_MODE_TAB,
            net.minecraft.resources.Identifier.withDefaultNamespace(name));
    }

    private BlockGallery() {
    }

    /** The blocks by category, read on the client thread (the creative tabs are built from the client's registries). */
    static Map<String, List<Block>> collect(Minecraft minecraft) {
        Map<String, List<Block>> categories = new LinkedHashMap<>();
        Set<Block> listed = new LinkedHashSet<>();
        if (minecraft.level != null) {
            CreativeModeTabs.tryRebuildTabContents(minecraft.level.enabledFeatures(), true,
                minecraft.level.registryAccess());
        }
        for (ResourceKey<CreativeModeTab> key : TABS) {
            List<Block> blocks = new ArrayList<>();
            for (ItemStack stack : BuiltInRegistries.CREATIVE_MODE_TAB.getValueOrThrow(key).getDisplayItems()) {
                if (stack.getItem() instanceof BlockItem item && placeable(item.getBlock()) && listed.add(item.getBlock())) {
                    blocks.add(item.getBlock());
                }
            }
            categories.put(key.identifier().getPath(), blocks);
        }
        List<Block> other = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (placeable(block) && !listed.contains(block)) {
                other.add(block);
            }
        }
        categories.put("other", other);
        return categories;
    }

    private static boolean placeable(Block block) {
        BlockState state = block.defaultBlockState();
        return !state.isAir() && !(block instanceof LiquidBlock);
    }

    /** How far south the rows go. */
    private static int depth(Map<String, List<Block>> categories) {
        int depth = 0;
        for (List<Block> blocks : categories.values()) {
            depth += rows(blocks) * PITCH;
        }
        return depth;
    }

    /** The rows of a category, and an empty one after it. */
    private static int rows(List<Block> blocks) {
        return Math.max(1, (blocks.size() + PER_ROW - 1) / PER_ROW) + 1;
    }

    static BoundingBox box(BlockPos origin, Map<String, List<Block>> categories) {
        return new BoundingBox(origin.getX() - 2, origin.getY() - 2, origin.getZ() - 2,
            origin.getX() + 4 + PER_ROW * PITCH, origin.getY() + HEIGHT - 1, origin.getZ() + depth(categories));
    }

    /**
     * Runs on the server thread, in a box already emptied. Returns the commands for the signs, which are easier to
     * write as commands.
     */
    static List<String> build(ServerLevel level, BlockPos origin, Map<String, List<Block>> categories) {
        int ox = origin.getX();
        int oy = origin.getY();
        BoundingBox box = box(origin, categories);
        // Two deep, so that a floor block swapped for water or sand has something under it.
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), oy - 2, box.minZ(), box.maxX(), oy - 1, box.maxZ())) {
            set(level, pos, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        List<String> signs = new ArrayList<>();
        int z = origin.getZ();
        for (Map.Entry<String, List<Block>> category : categories.entrySet()) {
            List<Block> blocks = category.getValue();
            String title = category.getKey().replace('_', ' ') + " (" + blocks.size() + ")";
            signs.add(String.format(Locale.ROOT,
                "setblock %d %d %d oak_sign[rotation=4]{front_text:{messages:[\"%s\",\"\",\"\",\"\"]}} strict",
                ox - 1, oy, z, title));
            for (int i = 0; i < blocks.size(); i++) {
                place(level, new BlockPos(ox + 2 + (i % PER_ROW) * PITCH, oy, z + (i / PER_ROW) * PITCH), blocks.get(i));
            }
            z += rows(blocks) * PITCH;
        }
        return signs;
    }

    private static void set(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, ShowcaseGround.QUIET);
    }

    /** Puts a block down with what it needs round it to stay. */
    private static void place(ServerLevel level, BlockPos pos, Block block) {
        BlockState state = supported(level, pos, block);
        set(level, pos, state);
        // The other half.
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            set(level, pos.above(), state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
        } else if (state.hasProperty(BlockStateProperties.BED_PART)) {
            set(level, pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING)),
                state.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
        }
        if (!state.getFluidState().isEmpty() || block instanceof IceBlock) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                set(level, pos.relative(side), Blocks.GLASS.defaultBlockState());
            }
        }
        if (block instanceof SaplingBlock) {
            // No room for a tree.
            set(level, pos.above(2), Blocks.GLASS.defaultBlockState());
        }
    }

    /**
     * The state of a block that holds where it is put, with the floor, wall or ceiling for it already there: its
     * default one on some floor if that does, else any of its states with something behind or over it. The default one
     * on the plain floor when nothing holds it (a portal without its frame).
     */
    private static BlockState supported(ServerLevel level, BlockPos pos, Block block) {
        BlockState usual = block.defaultBlockState();
        if (usual.hasProperty(BlockStateProperties.PERSISTENT)) {
            // Leaves without a tree wither.
            usual = usual.setValue(BlockStateProperties.PERSISTENT, true);
        }
        BlockPos floor = pos.below();
        if (block == Blocks.BIG_DRIPLEAF_STEM) {
            // It wants its leaf over it as well as its soil.
            set(level, pos.above(), Blocks.BIG_DRIPLEAF.defaultBlockState());
        }
        for (Block soil : SOILS) {
            set(level, floor, soil.defaultBlockState());
            if (usual.canSurvive(level, pos)) {
                return usual;
            }
        }
        // Sugar cane: sand with water beside it.
        BlockPos beside = floor.east();
        set(level, floor, Blocks.SAND.defaultBlockState());
        set(level, beside, Blocks.WATER.defaultBlockState());
        if (usual.canSurvive(level, pos)) {
            return usual;
        }
        set(level, beside, Blocks.SMOOTH_STONE.defaultBlockState());
        set(level, floor, Blocks.SMOOTH_STONE.defaultBlockState());
        for (BlockPos behind : List.of(pos.south(), pos.north(), pos.above())) {
            for (BlockState wall : BACKS) {
                set(level, behind, wall);
                if (usual.canSurvive(level, pos)) {
                    return usual;
                }
                for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                    if (state.getFluidState().isEmpty() && state.canSurvive(level, pos)) {
                        return state;
                    }
                }
            }
            set(level, behind, Blocks.AIR.defaultBlockState());
        }
        return usual;
    }
}
