package com.g2806.radiante.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

/**
 * Putting a gallery ({@link Showcase}, {@link BlockGallery}) down and joining it up.
 *
 * <p>Everything is put down without telling the blocks around it. A torch placed before its wall, or a wall taken away
 * before its torch, would otherwise fall off as an item. Once all of it stands, {@link #settle} joins the fences, panes
 * and stairs, and names whatever has nothing to hold on to. All of it runs on the server thread.
 */
final class ShowcaseGround {

    /** No neighbour is told, nothing drops, no container spills, nothing starts to fall or flow. */
    static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
        | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS | Block.UPDATE_SKIP_ON_PLACE;

    /** What a gallery's entities are tagged with, to be found again. */
    static final String TAG = "radiante_showcase";

    private ShowcaseGround() {
    }

    /**
     * Runs work with every chunk of the box loaded, its entities too. A gallery is longer than a short render distance
     * reaches, and what falls outside of it would not be built, nor its old entities found.
     */
    static void loaded(ServerLevel level, BoundingBox box, Runnable work) {
        List<ChunkPos> forced = new ArrayList<>();
        List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4),
            new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).toList();
        try {
            for (ChunkPos chunk : chunks) {
                if (level.setChunkForced(chunk.x(), chunk.z(), true)) {
                    forced.add(chunk);
                }
            }
            for (ChunkPos chunk : chunks) {
                level.waitForEntities(chunk, 0);
            }
            work.run();
        } finally {
            for (ChunkPos chunk : forced) {
                level.setChunkForced(chunk.x(), chunk.z(), false);
            }
        }
    }

    /** Empties the box: what stands in it, and the entities of a gallery that was there. */
    static void clear(ServerLevel level, BoundingBox box) {
        for (Entity entity : level.getEntitiesOfClass(Entity.class, AABB.of(box.inflatedBy(1)))) {
            if (entity.entityTags().contains(TAG)) {
                entity.discard();
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(),
            box.maxZ())) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIET);
        }
    }

    /**
     * Joins what joins (fences, panes, walls, stairs), as placing it by hand would have, and takes away anything that
     * dropped (once it is built, nothing should). Returns what has nothing to hold on to, which would fall off at the next change beside it: with a
     * gallery laid out right, nothing.
     */
    static List<String> settle(ServerLevel level, BoundingBox box) {
        List<String> loose = new ArrayList<>();
        // Twice: a stair or a fence looks at its neighbour's shape, which the first round may have changed.
        for (int round = 0; round < 2; round++) {
            loose.clear();
            for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(),
                box.maxZ())) {
                BlockState state = level.getBlockState(pos);
                if (state.isAir()) {
                    continue;
                }
                BlockState joined = Block.updateFromNeighbourShapes(state, level, pos);
                if (joined.isAir() || !state.canSurvive(level, pos)) {
                    loose.add(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath() + " at " + pos.getX() + " "
                        + pos.getY() + " " + pos.getZ());
                } else if (joined != state) {
                    level.setBlock(pos, joined, QUIET);
                }
            }
        }
        sweep(level, box);
        return loose;
    }

    /** What dropped all the same: a picture whose wall was taken, a boat. */
    private static void sweep(ServerLevel level, BoundingBox box) {
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, AABB.of(box.inflatedBy(1)))) {
            if (!item.entityTags().contains(TAG)) {
                item.discard();
            }
        }
    }
}
