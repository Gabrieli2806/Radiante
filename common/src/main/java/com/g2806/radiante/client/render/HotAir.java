package com.g2806.radiante.client.render;

import com.g2806.radiante.client.pipeline.PipelineSettings;
import com.g2806.radiante.client.pipeline.RtAttributes;
import com.g2806.radiante.client.proxy.vulkan.TextureProxy;
import com.g2806.radiante.compat.VersionCompat;
import java.nio.ByteBuffer;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/**
 * Where hot air rises: over lava, fire and lit campfires, for Heat Haze (post_render/post_heat_haze.frag). A texture of
 * 128 by 128 block columns wraps round the camera, one texel a column: the height of the hot block nearest to the
 * camera's own that has air over it (red and green, offset by 1024), how high its air rises (blue, in eighths of a
 * block; 0 for a column with none), and in alpha whether any column of its cell of 4 by 4 has one, so that a ray over
 * cool ground goes four blocks at a time.
 *
 * <p>A chunk is read again when a block changes in it, and each in its turn otherwise. Only sections whose palette holds
 * something hot are looked through, so the overworld costs next to nothing.
 */
public final class HotAir {

    private static final int TILES = 8;
    private static final int SIZE = TILES * 16;
    /** How far above and below the camera hot blocks are looked for. */
    private static final int REACH = 40;
    /** How high hot air rises, in eighths of a block: over lava, and over a fire. */
    private static final int LAVA_RISE = 24;
    private static final int FIRE_RISE = 16;

    private static final int[] tileX = new int[TILES * TILES];
    private static final int[] tileZ = new int[TILES * TILES];
    private static final boolean[] changed = new boolean[TILES * TILES];
    private static final boolean[] hot = new boolean[TILES * TILES];
    private static ClientLevel level;
    private static int texture = -1;
    private static int next;
    private static long readAt;
    private static boolean on;

    private HotAir() {
    }

    /**
     * Once a frame. x: the texture's id, 0 with the effect off or nothing hot near; yzw: where the camera is, in blocks of
     * the texture (x and z wrapped round it).
     */
    static Vector4f update(Minecraft minecraft, Vec3 camera) {
        long now = System.nanoTime();
        if (now - readAt > 250_000_000L) {
            readAt = now;
            on = PipelineSettings.isShaderPackToggleOn(RtAttributes.HEAT_HAZE_ATTRIBUTE);
        }
        ClientLevel world = minecraft.level;
        if (!on || world == null) {
            level = null;
            return new Vector4f(0.0f);
        }
        if (world != level) {
            level = world;
            Arrays.fill(tileX, Integer.MIN_VALUE);
            Arrays.fill(hot, false);
        }
        if (texture < 0) {
            texture = TextureProxy.generateTextureId();
            TextureProxy.prepareImage(texture, 1, SIZE, SIZE, VersionCompat.vkFormatRgba8());
            TextureProxy.setFilter(texture, 0, 0);
        }
        int cx = (int) Math.floor(camera.x) >> 4;
        int cz = (int) Math.floor(camera.z) >> 4;
        int cameraY = (int) Math.floor(camera.y);
        next = (next + 1) % (TILES * TILES);
        boolean any = false;
        for (int z = cz - TILES / 2; z < cz + TILES / 2; z++) {
            for (int x = cx - TILES / 2; x < cx + TILES / 2; x++) {
                int slot = slot(x, z);
                if (tileX[slot] != x || tileZ[slot] != z || changed[slot] || slot == next) {
                    tileX[slot] = x;
                    tileZ[slot] = z;
                    changed[slot] = false;
                    read(world, slot, cameraY);
                }
                any |= hot[slot];
            }
        }
        return !any ? new Vector4f(0.0f) : new Vector4f(texture, (float) (camera.x - Math.floor(camera.x / SIZE) * SIZE),
            (float) camera.y, (float) (camera.z - Math.floor(camera.z / SIZE) * SIZE));
    }

    /** A block changed: its chunk is read again on the next frame. */
    public static void onBlockChanged(BlockPos pos, BlockState before, BlockState after) {
        if (level != null && (riseOf(before) != 0 || riseOf(after) != 0 || before.isAir() != after.isAir())) {
            int slot = slot(pos.getX() >> 4, pos.getZ() >> 4);
            // Air over a hot block that comes or goes matters too, but only where something is hot.
            changed[slot] |= hot[slot] || riseOf(after) != 0;
        }
    }

    private static int slot(int chunkX, int chunkZ) {
        return (chunkZ & (TILES - 1)) * TILES + (chunkX & (TILES - 1));
    }

    private static int riseOf(BlockState state) {
        if (state.is(Blocks.LAVA)) {
            return LAVA_RISE;
        }
        boolean fire = state.is(BlockTags.FIRE)
            || state.is(BlockTags.CAMPFIRES) && state.getValue(BlockStateProperties.LIT);
        return fire ? FIRE_RISE : 0;
    }

    private static void read(ClientLevel world, int slot, int cameraY) {
        LevelChunk chunk = world.getChunkSource().getChunk(tileX[slot], tileZ[slot], ChunkStatus.FULL, false);
        int[] heights = new int[256];
        byte[] rises = new byte[256];
        boolean found = false;
        if (chunk != null) {
            BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
            LevelChunkSection[] sections = chunk.getSections();
            for (int i = 0; i < sections.length; i++) {
                int bottom = chunk.getSectionYFromSectionIndex(i) << 4;
                if (bottom + 15 < cameraY - REACH || bottom > cameraY + REACH || sections[i].hasOnlyAir()
                    || !sections[i].maybeHas(state -> riseOf(state) != 0)) {
                    continue;
                }
                for (int y = 0; y < 16; y++) {
                    for (int column = 0; column < 256; column++) {
                        int rise = riseOf(sections[i].getBlockState(column & 15, y, column >> 4));
                        if (rise == 0 || rises[column] != 0
                            && Math.abs(heights[column] - cameraY) <= Math.abs(bottom + y - cameraY)) {
                            continue;
                        }
                        above.set(tileX[slot] * 16 + (column & 15), bottom + y + 1, tileZ[slot] * 16 + (column >> 4));
                        if (chunk.getBlockState(above).isAir()) {
                            heights[column] = bottom + y;
                            rises[column] = (byte) rise;
                            found = true;
                        }
                    }
                }
            }
        }
        if (!found && !hot[slot] && tileUploaded(slot)) {
            return;
        }
        hot[slot] = found;
        ByteBuffer pixels = MemoryUtil.memCalloc(256 * 4);
        try {
            for (int column = 0; column < 256; column++) {
                if (rises[column] == 0) {
                    continue;
                }
                int height = Math.clamp(heights[column] + 1024, 0, 65535);
                pixels.put(column * 4, (byte) height).put(column * 4 + 1, (byte) (height >>> 8))
                    .put(column * 4 + 2, rises[column]);
                int cell = (column >> 6 << 6) + (column & 12);
                for (int z = 0; z < 4; z++) {
                    for (int x = 0; x < 4; x++) {
                        pixels.put((cell + z * 16 + x) * 4 + 3, (byte) 255);
                    }
                }
            }
            TextureProxy.queueUpload(MemoryUtil.memAddress(pixels), pixels.capacity(), 16, texture, 0, 0,
                (slot & (TILES - 1)) * 16, (slot / TILES) * 16, 16, 16, 0);
            uploaded[slot] = true;
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    /** Which tiles hold something of ours: before its first upload a tile of the texture holds what was in memory. */
    private static final boolean[] uploaded = new boolean[TILES * TILES];

    private static boolean tileUploaded(int slot) {
        return uploaded[slot];
    }
}
