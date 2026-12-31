package com.g2806.radiante.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/**
 * The ground a gallery ({@link Showcase}, {@link BlockGallery}) stands on: kept in a file of the world before anything
 * is built, and put back when the gallery is taken away.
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

    /** A gallery that stands in the world: which kind, where it starts, what it covers and the file of its ground. */
    record Site(String kind, BlockPos origin, BoundingBox box, Path file) {
    }

    private ShowcaseGround() {
    }

    /** How far over a gallery a hill or a tree is taken away: under the Nether's roof there is no end to it. */
    private static final int HILL = 40;

    /**
     * The box, up to the highest thing that stands in it: a hill cut at the gallery's height would hang over it, grass
     * and trees with nothing under them. Asked with the box's chunks loaded.
     */
    static BoundingBox upToTheTop(ServerLevel level, BoundingBox box) {
        int top = box.maxY();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                top = Math.max(top, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z));
            }
        }
        return within(level, new BoundingBox(box.minX(), box.minY(), box.minZ(), box.maxX(),
            Math.min(top, box.maxY() + HILL), box.maxZ()));
    }

    /** The part of a box the world has: a gallery may start near the top or the bottom of it. */
    private static BoundingBox within(ServerLevel level, BoundingBox box) {
        return new BoundingBox(box.minX(), Math.max(box.minY(), level.getMinY()), box.minZ(), box.maxX(),
            Math.min(box.maxY(), level.getMaxY()), box.maxZ());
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

    /**
     * Keeps what stands in the box and one block round it, then empties the box. False when the file could not be
     * written: the box is then left as it is.
     */
    static boolean take(ServerLevel level, String kind, BlockPos origin, BoundingBox box) {
        try {
            save(level, kind, origin, box);
        } catch (IOException e) {
            RadianteClient.LOGGER.warn("The ground of the showcase could not be kept; nothing is built", e);
            return false;
        }
        discardOwn(level, box);
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(),
            box.maxZ())) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIET);
        }
        seal(level, box);
        return true;
    }

    /**
     * The one block round the box, which is kept too: glass where the sea or loose sand would come in, and nothing
     * where something hung at what was taken away.
     */
    private static void seal(ServerLevel level, BoundingBox box) {
        BoundingBox outer = within(level, box.inflatedBy(1));
        for (BlockPos pos : BlockPos.betweenClosed(outer.minX(), box.minY(), outer.minZ(), outer.maxX(), outer.maxY(),
            outer.maxZ())) {
            if (box.isInside(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty() || state.getBlock() instanceof FallingBlock) {
                level.setBlock(pos, Blocks.GLASS.defaultBlockState(), QUIET);
            } else if (!state.isAir() && !state.canSurvive(level, pos)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIET);
            }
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

    /** What dropped all the same: a picture whose wall was taken, a boat, what lay on the ground before. */
    private static void sweep(ServerLevel level, BoundingBox box) {
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, AABB.of(box.inflatedBy(1)))) {
            if (!item.entityTags().contains(TAG)) {
                item.discard();
            }
        }
    }

    /** Takes a gallery away: its entities, its blocks, and the ground that was there comes back. */
    static void giveBack(ServerLevel level, Site site) {
        try {
            CompoundTag tag = NbtIo.readCompressed(site.file(), NbtAccounter.unlimitedHeap());
            discardOwn(level, site.box());
            restore(level, tag);
            sweep(level, site.box());
            lift(level, site.box());
            Files.deleteIfExists(site.file());
        } catch (IOException e) {
            RadianteClient.LOGGER.warn("The ground of the showcase could not be read: {}", site.file(), e);
        }
    }

    /** Animals that walked onto the gallery stand inside the hill that is back: up to where there is air. */
    private static void lift(ServerLevel level, BoundingBox box) {
        for (Mob mob : level.getEntitiesOfClass(Mob.class, AABB.of(box.inflatedBy(1)))) {
            for (int up = 0; up <= box.getYSpan() && !level.noCollision(mob); up++) {
                mob.setPos(mob.getX(), Math.floor(mob.getY()) + 1, mob.getZ());
            }
        }
    }

    private static void discardOwn(ServerLevel level, BoundingBox box) {
        for (Entity entity : level.getEntitiesOfClass(Entity.class, AABB.of(box.inflatedBy(1)))) {
            if (entity.entityTags().contains(TAG)) {
                entity.discard();
            }
        }
    }

    /** The galleries that stand in this dimension. */
    static List<Site> sites(ServerLevel level) {
        List<Site> sites = new ArrayList<>();
        Path folder = folder(level);
        if (!Files.isDirectory(folder)) {
            return sites;
        }
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".nbt")).toList()) {
                try {
                    CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
                    if (tag.getStringOr("dimension", "").equals(dimension(level))) {
                        sites.add(new Site(tag.getStringOr("kind", ""), position(tag, "origin"),
                            BoundingBox.fromCorners(position(tag, "from"), position(tag, "to")).inflatedBy(-1), file));
                    }
                } catch (IOException e) {
                    RadianteClient.LOGGER.warn("Not a showcase's ground: {}", file, e);
                }
            }
        } catch (IOException e) {
            RadianteClient.LOGGER.warn("The showcases of this world could not be listed", e);
        }
        return sites;
    }

    private static Path folder(ServerLevel level) {
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve("radiante").resolve("showcase");
    }

    private static String dimension(ServerLevel level) {
        return level.dimension().identifier().toString();
    }

    private static BlockPos position(CompoundTag tag, String name) {
        int[] at = tag.getIntArray(name).orElse(new int[3]);
        return at.length == 3 ? new BlockPos(at[0], at[1], at[2]) : BlockPos.ZERO;
    }

    private static int[] numbers(Vec3i pos) {
        return new int[] {pos.getX(), pos.getY(), pos.getZ()};
    }

    private static void save(ServerLevel level, String kind, BlockPos origin, BoundingBox inner) throws IOException {
        // Not cut to the world's height: air stands for what is beyond it, and reading it back gives the same box.
        BoundingBox box = inner.inflatedBy(1);
        Map<BlockState, Integer> palette = new HashMap<>();
        ListTag states = new ListTag();
        ListTag blockEntities = new ListTag();
        int[] blocks = new int[box.getXSpan() * box.getYSpan() * box.getZSpan()];
        int next = 0;
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(),
            box.maxZ())) {
            BlockState state = level.getBlockState(pos);
            Integer known = palette.get(state);
            if (known == null) {
                known = palette.size();
                palette.put(state, known);
                states.add(NbtUtils.writeBlockState(state));
            }
            blocks[next++] = known;
            BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
            if (blockEntity != null) {
                blockEntities.add(blockEntity.saveWithFullMetadata(level.registryAccess()));
            }
        }
        CompoundTag tag = new CompoundTag();
        tag.putString("kind", kind);
        tag.putString("dimension", dimension(level));
        tag.putIntArray("origin", numbers(origin));
        tag.putIntArray("from", new int[] {box.minX(), box.minY(), box.minZ()});
        tag.putIntArray("to", new int[] {box.maxX(), box.maxY(), box.maxZ()});
        tag.put("palette", states);
        tag.putIntArray("blocks", blocks);
        tag.put("block_entities", blockEntities);
        Path folder = folder(level);
        Files.createDirectories(folder);
        NbtIo.writeCompressed(tag, folder.resolve(level.dimension().identifier().toDebugFileName() + "_" + origin.getX()
            + "_" + origin.getY() + "_" + origin.getZ() + ".nbt"));
    }

    private static void restore(ServerLevel level, CompoundTag tag) throws IOException {
        var lookup = level.registryAccess().lookupOrThrow(Registries.BLOCK);
        List<BlockState> palette = new ArrayList<>();
        ListTag states = tag.getListOrEmpty("palette");
        for (int i = 0; i < states.size(); i++) {
            palette.add(NbtUtils.readBlockState(lookup, states.getCompoundOrEmpty(i)));
        }
        BlockPos from = position(tag, "from");
        BlockPos to = position(tag, "to");
        BoundingBox box = BoundingBox.fromCorners(from, to);
        int[] blocks = tag.getIntArray("blocks").orElse(new int[0]);
        if (blocks.length != box.getXSpan() * box.getYSpan() * box.getZSpan()) {
            throw new IOException("a file cut short: " + blocks.length + " blocks");
        }
        int next = 0;
        for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
            level.setBlock(pos, palette.get(blocks[next++]), QUIET);
        }
        ListTag blockEntities = tag.getListOrEmpty("block_entities");
        for (int i = 0; i < blockEntities.size(); i++) {
            CompoundTag data = blockEntities.getCompoundOrEmpty(i);
            BlockPos pos = new BlockPos(data.getIntOr("x", 0), data.getIntOr("y", 0), data.getIntOr("z", 0));
            BlockEntity blockEntity = BlockEntity.loadStatic(pos, level.getBlockState(pos), data, level.registryAccess());
            if (blockEntity != null) {
                level.setBlockEntity(blockEntity);
            }
        }
    }
}
