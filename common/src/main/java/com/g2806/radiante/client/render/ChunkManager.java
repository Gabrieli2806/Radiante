package com.g2806.radiante.client.render;

import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.proxy.world.ChunkProxy;
import com.g2806.radiante.compat.VersionCompat;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.joml.Vector3fc;
import org.lwjgl.system.MemoryUtil;
import static com.g2806.radiante.client.render.BlockKinds.*;

/**
 * Compiles world sections into the renderer's PBR geometry. Sections are laid out exactly like Minecraft's
 * rotating section grid so the shaders can look a chunk up from a section coordinate.
 */
public final class ChunkManager {
    /** Blocks a quad lying on another's plane is lifted: enough for the tracer to tell them apart, too little to see. */
    static final float COPLANAR_LIFT = 0.0008f;
    /** How many faces per direction a block's quads are compared against for layers (stackedOnEarlierFace). */
    private static final int FACES_KEPT = 8;

    static final int VERTEX_FORMAT_PBR = 12;
    public static final int GEOMETRY_TYPE_WORLD_SOLID = 1;
    public static final int GEOMETRY_TYPE_WORLD_TRANSPARENT = 2;
    /**
     * Slots past the section grid, lent to far terrain that is not in Minecraft's sections (Distant Horizons LODs,
     * see compat.distanthorizons). They are traced like any section, but no section coordinate ever maps to one.
     */
    public static final int EXTRA_SLOTS = 2048;
    static final int MAX_REGION_SNAPSHOTS_PER_FRAME = 96;
    /**
     * Rebuilds of nearby sections compiled on the render thread per frame. A falling block landing or a piston
     * finishing its move swaps the moving block for terrain in one tick; built in the background, the terrain
     * arrives a frame or more after the moving block is gone and the block blinks out in between.
     */
    static final int MAX_SYNC_REBUILDS_PER_FRAME = 4;

    static final ThreadLocal<SectionCompileScratch> SCRATCH = ThreadLocal.withInitial(SectionCompileScratch::new);

    static ExecutorService executor;
    static final AtomicInteger pendingBuilds = new AtomicInteger();
    /** Section uploads hold the read lock; replacing the section grid takes the write lock. */
    static final ReentrantReadWriteLock GRID_LOCK = new ReentrantReadWriteLock();
    static volatile int generation;

    // Written when the grid is replaced (render thread, under the write lock) and read by the section builders.
    static volatile int gridSizeXZ;
    static volatile int gridSizeY;
    static volatile int minSectionY;
    static final LongOpenHashSet compiledSections = new LongOpenHashSet();
    /** Columns whose sections changed since {@link #updateLodCoverage} last looked; guarded by compiledSections. */
    static final LongOpenHashSet dirtyColumns = new LongOpenHashSet();
    /** Columns {@link #isColumnBuilt} held for when last looked at; guarded by compiledSections. */
    static final LongOpenHashSet builtColumns = new LongOpenHashSet();
    static boolean coverageDirty = true;
    static int coverageOriginX = Integer.MIN_VALUE;
    static int coverageOriginZ = Integer.MIN_VALUE;
    static int coverageSize;
    static boolean forceAllDirty;
    /** Whether block faces keep vanilla's face shading in their colour (RtAttributes.FACE_SHADING_ATTRIBUTE). */
    static volatile boolean faceShading = true;
    /**
     * Whether foliage is meshed with wind codes (RtAttributes.WIND_ATTRIBUTE). Without them nothing sways, and the
     * renderer neither moves nor refits anything: the wind costs nothing while it is off.
     */
    static volatile boolean wind;
    /** Frost is laid on glass where it snows (GlassFrost), and the glass Seamless Glass joins into sheets. */
    static volatile boolean glassFrost;
    static volatile boolean seamlessBlocks;
    static volatile boolean seamlessPanes;
    /**
     * Newest build handed out for each section. A synchronous rebuild can overtake an older one still running in
     * the background, and the older one must not land on top of it afterwards.
     */
    static final java.util.concurrent.ConcurrentHashMap<Long, Integer> latestBuild =
        new java.util.concurrent.ConcurrentHashMap<>();
    static final AtomicInteger buildSequence = new AtomicInteger();
    /**
     * The section each grid slot currently holds. Builds are queued faster than they run, so after a teleport the
     * queue is still full of sections from where the player was; by the time one of those finishes, its slot belongs
     * to a section at the new location. Checking ownership drops that work before it is compiled, and stops a late
     * one from writing the old area back into a slot that now stands somewhere else.
     */
    static java.util.concurrent.atomic.AtomicLongArray slotOwner =
        new java.util.concurrent.atomic.AtomicLongArray(0);
    static final long NO_OWNER = Long.MIN_VALUE;

    private ChunkManager() {
    }

    public static synchronized void onTrackerCreated(SectionUpdateTracker tracker, int renderDistance, int minSection,
        int maxSection) {
        shutdown();
        GRID_LOCK.writeLock().lock();
        try {
            generation++;
            resetGrid(renderDistance, minSection, maxSection);
        } finally {
            GRID_LOCK.writeLock().unlock();
        }
    }

    static void resetGrid(int renderDistance, int minSection, int maxSection) {
        gridSizeXZ = renderDistance * 2 + 1;
        gridSizeY = maxSection - minSection + 1;
        minSectionY = minSection;
        synchronized (CHANGED) {
            CHANGED.clear();
        }
        synchronized (compiledSections) {
            compiledSections.clear();
            dirtyColumns.clear();
            builtColumns.clear();
            coverageDirty = true;
        }
        latestBuild.clear();
        slotOwner = new java.util.concurrent.atomic.AtomicLongArray(gridSizeXZ * gridSizeXZ * gridSizeY);
        for (int i = 0; i < slotOwner.length(); i++) {
            slotOwner.set(i, NO_OWNER);
        }
        forceAllDirty = true;
        executor = Executors.newFixedThreadPool(Math.max(1, Options.chunkBuildingThreads), runnable -> {
            Thread thread = new Thread(() -> {
                try {
                    runnable.run();
                } finally {
                    // Its writers hold native memory, some megabytes a thread. A new set of threads comes with every
                    // resource reload, dimension and world, and what the old ones held was never given back.
                    SCRATCH.get().close();
                    SCRATCH.remove();
                }
            }, "Radiante Section Builder");
            thread.setDaemon(true);
            // Below the render thread, so a burst of loading chunks costs load time rather than frame rate.
            thread.setPriority(Thread.NORM_PRIORITY - 2);
            return thread;
        });
        ChunkProxy.init(gridSizeXZ * gridSizeXZ * gridSizeY + EXTRA_SLOTS, gridSizeXZ, gridSizeY, gridSizeXZ,
            minSection);
    }

    public static synchronized void shutdown() {
        RadianteRenderer.resetLevelFrames();
        // Builder threads upload under the read lock and check the generation first. Bumping it under the write
        // lock waits out any upload in flight and turns away every later one, so none reaches a renderer that is
        // being torn down; one did on quitting, and the game died in native code.
        GRID_LOCK.writeLock().lock();
        try {
            generation++;
            if (executor != null) {
                executor.shutdownNow();
                executor = null;
            }
        } finally {
            GRID_LOCK.writeLock().unlock();
        }
        pendingBuilds.set(0);
    }

    /** Bumped whenever the renderer's slots are replaced; geometry uploaded under an older one is gone. */
    /** Section builds queued and not finished, for F3. */
    public static int pendingBuilds() {
        return pendingBuilds.get();
    }

    public static int generation() {
        return generation;
    }

    /**
     * Uploads geometry into one of the {@link #EXTRA_SLOTS}, placed at {@code origin}; vertex positions are relative
     * to it. Dropped when the slots were replaced since {@code expectedGeneration}. The vertex blocks stay the
     * caller's to free.
     */
    public static void submitExtraGeometry(int expectedGeneration, int extraIndex, BlockPos origin,
        int[] geometryTypes, String[] names, int atlasId, int[] vertexCounts, long[] vertices) {
        if (extraIndex < 0 || extraIndex >= EXTRA_SLOTS) {
            throw new IllegalArgumentException("extra slot " + extraIndex);
        }
        GRID_LOCK.readLock().lock();
        try {
            if (expectedGeneration == generation && executor != null) {
                submitGeometry(extraSlotBase() + extraIndex, origin, geometryTypes, names, atlasId, vertexCounts,
                    vertices, false);
            }
        } finally {
            GRID_LOCK.readLock().unlock();
        }
    }

    /** Whether the renderer draws the latest geometry handed to this extra slot (no build of it still pending). */
    public static boolean isExtraSlotCurrent(int expectedGeneration, int extraIndex) {
        GRID_LOCK.readLock().lock();
        try {
            return expectedGeneration == generation && executor != null
                && ChunkProxy.isSlotCurrent(extraSlotBase() + extraIndex);
        } finally {
            GRID_LOCK.readLock().unlock();
        }
    }

    /** Empties one of the {@link #EXTRA_SLOTS}. */
    public static void clearExtraSlot(int expectedGeneration, int extraIndex) {
        GRID_LOCK.readLock().lock();
        try {
            if (expectedGeneration == generation && executor != null) {
                ChunkProxy.invalidateSingle(extraSlotBase() + extraIndex);
            }
        } finally {
            GRID_LOCK.readLock().unlock();
        }
    }

    static int extraSlotBase() {
        return gridSizeXZ * gridSizeXZ * gridSizeY;
    }

    /** Hands geometry to the renderer; the vertex blocks stay the caller's to free. */
    static void submitGeometry(int slot, BlockPos origin, int[] geometryTypes, String[] names, int atlasId,
        int[] vertexCounts, long[] vertices, boolean important) {
        int count = vertices.length;
        long geometryTypesPtr = MemoryUtil.nmemCalloc(count, Integer.BYTES);
        long geometryGroupNames = MemoryUtil.nmemCalloc(count, Long.BYTES);
        long geometryTextures = MemoryUtil.nmemCalloc(count, Integer.BYTES);
        long vertexFormats = MemoryUtil.nmemCalloc(count, Integer.BYTES);
        long vertexCountsPtr = MemoryUtil.nmemCalloc(count, Integer.BYTES);
        long verticesPtr = MemoryUtil.nmemCalloc(count, Long.BYTES);
        long[] namePtrs = new long[count];

        try {
            for (int i = 0; i < count; i++) {
                namePtrs[i] = MemoryUtil.memAddress(MemoryUtil.memUTF8(names[i], true));
                MemoryUtil.memPutInt(geometryTypesPtr + (long) i * Integer.BYTES, geometryTypes[i]);
                MemoryUtil.memPutAddress(geometryGroupNames + (long) i * Long.BYTES, namePtrs[i]);
                MemoryUtil.memPutInt(geometryTextures + (long) i * Integer.BYTES, atlasId);
                MemoryUtil.memPutInt(vertexFormats + (long) i * Integer.BYTES, VERTEX_FORMAT_PBR);
                MemoryUtil.memPutInt(vertexCountsPtr + (long) i * Integer.BYTES, vertexCounts[i]);
                MemoryUtil.memPutAddress(verticesPtr + (long) i * Long.BYTES, vertices[i]);
            }

            ChunkProxy.rebuild(origin.getX(), origin.getY(), origin.getZ(), slot, count, geometryTypesPtr,
                geometryGroupNames, geometryTextures, vertexFormats, vertexCountsPtr, verticesPtr, important);
        } finally {
            MemoryUtil.nmemFree(geometryTypesPtr);
            MemoryUtil.nmemFree(geometryGroupNames);
            MemoryUtil.nmemFree(geometryTextures);
            MemoryUtil.nmemFree(vertexFormats);
            MemoryUtil.nmemFree(vertexCountsPtr);
            MemoryUtil.nmemFree(verticesPtr);
            for (long name : namePtrs) {
                MemoryUtil.nmemFree(name);
            }
        }
    }

    public static void markAllDirty() {
        forceAllDirty = true;
    }

    public static int slotOf(long sectionNode) {
        int gridX = Math.floorMod(SectionPos.x(sectionNode), gridSizeXZ);
        int gridY = SectionPos.y(sectionNode) - minSectionY;
        int gridZ = Math.floorMod(SectionPos.z(sectionNode), gridSizeXZ);
        if (gridY < 0 || gridY >= gridSizeY) {
            return -1;
        }
        return (gridZ * gridSizeY + gridY) * gridSizeXZ + gridX;
    }

    /**
     * Sections whose tracker state changed since the last frame: made dirty by a block change, or scrolled into view
     * by the tracker's rotating grid. Filled from {@code SectionDirtyStateMixin}.
     */
    static final LongArrayList CHANGED = new LongArrayList();
    /** Dirty sections still waiting to be built, typically because their neighbours are not loaded yet. */
    static final LongOpenHashSet pendingDirty = new LongOpenHashSet();
    /** Per frame: whether all chunks around a column are loaded. All sections of a column share the answer. */
    static final Long2ByteOpenHashMap columnReady = new Long2ByteOpenHashMap();
    static long[] readyNodes = new long[256];
    static long[] readyKeys = new long[256];

    public static void onSectionChanged(long sectionNode) {
        // Nothing drains the list while the renderer is off for good, so it would only grow.
        if (!RadianteRenderer.isActive()) {
            return;
        }
        synchronized (CHANGED) {
            CHANGED.add(sectionNode);
        }
    }

    static long[] drainChanged() {
        synchronized (CHANGED) {
            long[] nodes = CHANGED.toLongArray();
            CHANGED.clear();
            return nodes;
        }
    }

    /**
     * Snapshots dirty sections on the render thread and queues them for compilation.
     *
     * <p>Only the sections the tracker reports as changed are looked at; walking every section each frame cost
     * over ten milliseconds at a 32 chunk render distance, most of it re-checking the neighbours of sections at the
     * edge of the loaded area that could not be built yet anyway.
     */
    public static void update(ClientLevel level, SectionUpdateTracker tracker, SectionPos cameraSection) {
        if (executor == null || level == null) {
            return;
        }

        ChunkProxy.updateSectionPos(cameraSection.x(), cameraSection.y(), cameraSection.z());

        boolean shading = com.g2806.radiante.client.pipeline.PipelineSettings.isShaderPackToggleOn(
            com.g2806.radiante.client.pipeline.RtAttributes.FACE_SHADING_ATTRIBUTE);
        if (shading != faceShading) {
            faceShading = shading;
            forceAllDirty = true;
        }
        boolean windOn = com.g2806.radiante.client.pipeline.PipelineSettings.isShaderPackToggleOn(
            com.g2806.radiante.client.pipeline.RtAttributes.WIND_ATTRIBUTE);
        if (windOn != wind) {
            wind = windOn;
            forceAllDirty = true;
        }
        // Frost on glass is meshed (GlassFrost): whether it is on, and which glass Seamless Glass joins, change what
        // every glass block's section holds.
        boolean frost = Options.snowAccumulation;
        boolean seamless = com.g2806.radiante.client.pipeline.PipelineSettings.isShaderPackToggleOn(
            com.g2806.radiante.client.pipeline.RtAttributes.SEAMLESS_GLASS_ATTRIBUTE);
        String scope = seamless ? com.g2806.radiante.client.pipeline.PipelineSettings.getShaderPackValue(
            "render_pipeline.module.ray_tracing.attribute.seamless_glass_scope") : null;
        boolean joinBlocks = seamless && (scope == null || !scope.endsWith(".panes"));
        boolean joinPanes = seamless && (scope == null || !scope.endsWith(".blocks"));
        if (frost != glassFrost || joinBlocks != seamlessBlocks || joinPanes != seamlessPanes) {
            glassFrost = frost;
            seamlessBlocks = joinBlocks;
            seamlessPanes = joinPanes;
            forceAllDirty = true;
        }
        boolean rebuildAll = forceAllDirty;
        forceAllDirty = false;
        // Relocating a slot takes the grid's write lock, so a builder thread cannot check the slot's owner, lose it
        // to the relocation, and then upload the old section into it anyway. Taken only on frames that move a slot.
        boolean[] relocating = new boolean[1];
        try {
            if (rebuildAll) {
                pendingDirty.clear();
                ((SectionTrackerAccess) tracker).radiante$forEachSection(state -> {
                    long node = state.getSectionNode();
                    relocateIfMoved(node, relocating);
                    state.setDirty(false);
                });
            }
            for (long node : drainChanged()) {
                relocateIfMoved(node, relocating);
                pendingDirty.add(node);
            }
        } finally {
            if (relocating[0]) {
                GRID_LOCK.writeLock().unlock();
            }
        }

        if (pendingDirty.isEmpty()) {
            return;
        }

        int cameraX = cameraSection.x();
        int cameraY = cameraSection.y();
        int cameraZ = cameraSection.z();
        columnReady.clear();
        int readyCount = 0;
        LongIterator iterator = pendingDirty.iterator();
        while (iterator.hasNext()) {
            long node = iterator.nextLong();
            SectionUpdateTracker.SectionDirtyState state = tracker.getDirtyState(node);
            if (state == null || state.getSectionNode() != node || !state.isDirty() || slotOf(node) < 0) {
                iterator.remove();
                continue;
            }
            long column = ((long) SectionPos.x(node) << 32) | (SectionPos.z(node) & 0xFFFFFFFFL);
            byte ready = columnReady.getOrDefault(column, (byte) -1);
            if (ready < 0) {
                ready = tracker.hasAllNeighbors(level, node) ? (byte) 1 : (byte) 0;
                columnReady.put(column, ready);
            }
            if (ready == 0) {
                continue;
            }
            if (readyCount == readyNodes.length) {
                readyNodes = java.util.Arrays.copyOf(readyNodes, readyCount * 2);
                readyKeys = java.util.Arrays.copyOf(readyKeys, readyCount * 2);
            }
            long dx = SectionPos.x(node) - cameraX;
            long dy = SectionPos.y(node) - cameraY;
            long dz = SectionPos.z(node) - cameraZ;
            readyNodes[readyCount] = node;
            // Nearest first: distance in the high bits, the index in the low ones, sorted as plain longs.
            readyKeys[readyCount] = ((dx * dx + dy * dy + dz * dz) << 32) | readyCount;
            readyCount++;
        }
        if (readyCount == 0) {
            return;
        }
        java.util.Arrays.sort(readyKeys, 0, readyCount);

        RenderRegionCache cache = new RenderRegionCache();
        BlockPos cameraBlock = cameraSection.center();
        int snapshots = 0;
        int syncRebuilds = 0;
        // Snapshots are taken on the render thread, and each copies the blocks of a section and its neighbours.
        // Taking more than the builders can work through only moves that cost into the frame and leaves a backlog
        // that goes stale the moment the player moves on, so the queue is kept a few sections deep per builder.
        int backlogLimit = Math.max(8, Options.chunkBuildingThreads * 4);
        for (int i = 0; i < readyCount; i++) {
            if (snapshots >= MAX_REGION_SNAPSHOTS_PER_FRAME || pendingBuilds.get() >= backlogLimit) {
                break;
            }

            long node = readyNodes[(int) (readyKeys[i] & 0xFFFFFFFFL)];
            SectionUpdateTracker.SectionDirtyState state = tracker.getDirtyState(node);
            if (state == null) {
                pendingDirty.remove(node);
                continue;
            }

            state.setNotDirty();
            pendingDirty.remove(node);
            snapshots++;
            int slot = slotOf(node);
            RenderSectionRegion region = cache.createRegion(level, node);
            boolean important = distanceSqr(node, cameraBlock) < 768.0;
            int buildGeneration = generation;
            int sequence = buildSequence.incrementAndGet();
            latestBuild.put(node, sequence);

            // Only rebuilds: a first build near the player happens while loading in, where a hitch is worse than
            // a section showing up a frame late.
            if (important && syncRebuilds < MAX_SYNC_REBUILDS_PER_FRAME && isSectionReady(node)) {
                syncRebuilds++;
                try {
                    compile(slot, node, region, true, buildGeneration, sequence);
                } catch (Throwable t) {
                    RadianteRenderer.LOGGER.error("Failed to compile section {}", SectionPos.of(node), t);
                }
                continue;
            }

            pendingBuilds.incrementAndGet();
            executor.execute(() -> {
                try {
                    compile(slot, node, region, important, buildGeneration, sequence);
                } catch (Throwable t) {
                    RadianteRenderer.LOGGER.error("Failed to compile section {}", SectionPos.of(node), t);
                } finally {
                    pendingBuilds.decrementAndGet();
                }
            });
        }
    }

    /** Points a grid slot at the section now occupying it, dropping whatever the old section left there. */
    static void relocateIfMoved(long node, boolean[] relocating) {
        int slot = slotOf(node);
        if (slot < 0 || slot >= slotOwner.length() || slotOwner.get(slot) == node) {
            return;
        }
        if (!relocating[0]) {
            GRID_LOCK.writeLock().lock();
            relocating[0] = true;
        }
        long evicted = slotOwner.getAndSet(slot, node);
        synchronized (compiledSections) {
            compiledSections.remove(node);
            dirtyColumns.add(columnOf(node));
            if (evicted != NO_OWNER) {
                compiledSections.remove(evicted);
                dirtyColumns.add(columnOf(evicted));
            }
        }
        if (evicted != NO_OWNER) {
            latestBuild.remove(evicted);
            pendingDirty.remove(evicted);
        }
        ChunkProxy.relocateSingle(slot, SectionPos.sectionToBlockCoord(SectionPos.x(node)),
            SectionPos.sectionToBlockCoord(SectionPos.y(node)), SectionPos.sectionToBlockCoord(SectionPos.z(node)));
    }

    /**
     * The layer a block's quad is traced in: Minecraft's, but a cut-out texture with smoothed edges (a high
     * resolution pack's leaves), which Minecraft puts with the translucent ones, as the cut-out it is
     * (BlockKinds.cutoutWithSmoothedEdges). Glass and the blended blocks keep theirs.
     */
    static ChunkSectionLayer layerOf(BakedQuad quad, SectionCompileScratch scratch) {
        ChunkSectionLayer layer = quad.materialInfo().layer();
        if (layer == ChunkSectionLayer.TRANSLUCENT && !scratch.blockIsGlass && !scratch.blockIsBlend
            && BlockKinds.cutoutWithSmoothedEdges(quad.materialInfo().sprite().contents())) {
            return ChunkSectionLayer.CUTOUT;
        }
        return layer;
    }

    /** Whether it snows at a block: where glass frosts over (GlassFrost). False when the biome cannot be read. */
    private static boolean snowsAt(Minecraft minecraft, BlockPos pos) {
        ClientLevel level = minecraft.level;
        if (level == null) {
            return false;
        }
        try {
            return level.getBiome(pos).value().getPrecipitationAt(pos, level.getSeaLevel())
                == net.minecraft.world.level.biome.Biome.Precipitation.SNOW;
        } catch (RuntimeException unloaded) {
            return false;
        }
    }

    /** The snow block's texture, whose colour the frost takes; null before the atlas is there. */
    private static net.minecraft.client.renderer.texture.TextureAtlasSprite snowSprite(Minecraft minecraft) {
        try {
            return minecraft.getAtlasManager().getAtlasOrThrow(net.minecraft.data.AtlasIds.BLOCKS)
                .getSprite(net.minecraft.resources.Identifier.withDefaultNamespace("block/snow"));
        } catch (RuntimeException missing) {
            return null;
        }
    }

    static double distanceSqr(long sectionNode, BlockPos cameraBlock) {
        return SectionPos.of(sectionNode).center().distSqr(cameraBlock);
    }

    static boolean ownsSlot(int slot, long sectionNode) {
        java.util.concurrent.atomic.AtomicLongArray owners = slotOwner;
        return slot >= 0 && slot < owners.length() && owners.get(slot) == sectionNode;
    }

    static boolean isLatestBuild(long sectionNode, int sequence) {
        Integer latest = latestBuild.get(sectionNode);
        return latest == null || latest == sequence;
    }

    static void compile(int slot, long sectionNode, RenderSectionRegion region, boolean important,
        int buildGeneration, int sequence) {
        // Queued before a teleport or superseded by a newer build: compiling it would only delay the sections that
        // are actually around the player.
        if (buildGeneration != generation || !ownsSlot(slot, sectionNode) || !isLatestBuild(sectionNode, sequence)) {
            return;
        }

        SectionCompileScratch scratch = SCRATCH.get();
        scratch.reset();

        Minecraft minecraft = Minecraft.getInstance();
        int atlasId = TextureTracker.idOf(TextureAtlas.LOCATION_BLOCKS);

        ModelBlockRenderer blockRenderer = scratch.blockRenderer(minecraft);
        FluidRenderer fluidRenderer = scratch.fluidRenderer(minecraft);

        BlockPos origin = SectionPos.of(sectionNode).origin();
        BlockPos max = origin.offset(15, 15, 15);

        // Vanilla's fixed face shading (its cardinal lighting) comes multiplied into the colour of every face, and is
        // divided back out unless it is wanted (FACE_SHADING_ATTRIBUTE): the colour left is the block's tint alone.
        boolean unshade = !faceShading;
        boolean windOn = wind;
        // The lights Bedrock RTX adds at torches, lanterns and end rods, where blocks cast their glow as it does.
        boolean pointLights = com.g2806.radiante.client.pipeline.PipelineSettings.castsBedrockGlow();
        net.minecraft.world.level.CardinalLighting cardinal = region.cardinalLighting();
        BlockQuadOutput quadOutput = (x, y, z, quad, instance) -> {
            if (scratch.dropInwardFaces && facesInward(quad)) {
                return;
            }
            if (scratch.torchHalo && isTorchHalo(quad)) {
                // Seen through, with a glow of its own that lights nothing (the torch's point light does).
                PBRVertexWriter halo = scratch.glowWriter(ChunkSectionLayer.TRANSLUCENT, atlasId)
                    .alphaMode(PBRVertexWriter.ALPHA_MODE_STOCHASTIC).albedoEmission(TORCH_HALO_GLOW).castLight(0.0f)
                    .alphaScale(TORCH_HALO_ALPHA);
                halo.putBlockBakedQuad(x, y, z, quad, instance);
                if (scratch.wallTorch) {
                    net.minecraft.client.renderer.texture.TextureAtlasSprite sprite = quad.materialInfo().sprite();
                    halo.setLastQuadUv(sprite.getU0() + (sprite.getU1() - sprite.getU0()) * WALL_TORCH_HALO_U,
                        sprite.getV0() + (sprite.getV1() - sprite.getV0()) * WALL_TORCH_HALO_V);
                }
                halo.alphaScale(1.0f);
                return;
            }
            if (unshade) {
                float shade = VersionCompat.faceShade(cardinal, quad);
                if (shade > 0.0f && shade != 1.0f) {
                    VersionCompat.scaleQuadShade(instance, 1.0f / shade);
                }
            }
            // Powered dust's own quads (not the overlay drawn over it) glow by its power and cast light from the face
            // turned toward its block, the one lying open on the floor or wall it is on.
            PBRVertexWriter quadWriter = scratch.dustPower > 0 && RedstoneGlow.isDust(quad)
                ? scratch.glowWriter(quad.materialInfo().layer(), atlasId)
                    .albedoEmission(RedstoneGlow.seenGlow(scratch.dustPower))
                    .castColor(RedstoneGlow.castColor(scratch.dustPower))
                    .castLight(facesInward(quad) ? RedstoneGlow.castLight(scratch.dustPower, quad.materialInfo().sprite())
                        : 0.0f)
                : scratch.writer(layerOf(quad, scratch), atlasId);
            // A second face on the plane of one already written (the grass block's tinted side overlay over its side
            // texture) would tie with it for every ray: the tracer showed the untinted base on some blocks and the
            // overlay on others. Lifted a hair, the overlay always wins, as it is drawn over the base in vanilla.
            // Only a face that covers part of the earlier one is such a layer: the two side faces of a stair's steps
            // lie on one plane side by side, and the second, taken for a layer, lost its carved surface (#79).
            quadWriter.layerOffset(scratch.stackedOnEarlierFace(quad) ? COPLANAR_LIFT : 0.0f);
            quadWriter.putBlockBakedQuad(x, y, z, quad, instance);
            quadWriter.layerOffset(0.0f);
            if (scratch.collectPanel || scratch.collectFrost) {
                scratch.panelQuads.add(quad);
            }
        };
        // Lava's surface glows evenly at a level 15 glow, except where blocks cast their glow as Bedrock RTX does:
        // there only its emission map lights it (Java's texture, each texel by its yellow: EmissionTiles). The even
        // glow on top washed it out into a flat orange.
        boolean lavaGlow = !pointLights;
        FluidRenderer.Output fluidOutput = VersionCompat.fluidOutput(
            layer -> scratch.writer(layer, atlasId).water(scratch.fluidIsWater).lava(scratch.fluidIsLava).computeQuadNormals(true)
                .waterLight(scratch.waterLit ? scratch.waterLight : null, scratch.waterX, scratch.waterZ)
                .unshadeQuads(unshade ? cardinal : null)
                .albedoEmission(scratch.fluidIsLava && lavaGlow ? Glow.LAVA : 0.0f));

        for (BlockPos pos : BlockPos.betweenClosed(origin, max)) {
            BlockState blockState = region.getBlockState(pos);
            if (blockState.isAir()) {
                continue;
            }
            scratch.blockIsGlass = isGlass(blockState);
            scratch.blockIsBlend = isBlend(blockState);
            scratch.dustPower = RedstoneGlow.power(blockState);
            // Dust glows by its power alone (RedstoneGlow): marked unlit, a pack's emission map for its sprites
            // does not make it glow at every power.
            scratch.blockCastScale = EmissionTiles.castScale(blockState);
            scratch.blockCastHue = EmissionTiles.castHue(blockState);
            scratch.blockIsUnlit = (EmissionTiles.isUnlit(blockState) && scratch.blockCastScale == 1.0f) || scratch.dustPower >= 0;
            scratch.blockIsPlant = isPlant(blockState);
            scratch.blockIsLeaves = isLeaves(blockState);
            scratch.blockIsFrost = isFrost(blockState);
            scratch.blockIsThin = isThin(blockState);
            scratch.blockIsPane = scratch.blockIsGlass && isGlassPane(blockState);
            scratch.windKind = PBRVertexWriter.WIND_NONE;
            if (windOn) {
                setWind(scratch, region, pos, blockState, SectionPos.sectionRelative(pos.getY()));
            }
            int blockWind = scratch.windKind;
            if (scratch.blockIsPane) {
                scratch.paneCapUp = !isGlass(region.getBlockState(pos.above()));
                scratch.paneCapDown = !isGlass(region.getBlockState(pos.below()));
            }

            FluidState fluidState = blockState.getFluidState();
            if (!fluidState.isEmpty()) {
                scratch.blockIsGlass = false;
                scratch.blockIsBlend = false;
                scratch.blockIsUnlit = false;
                scratch.blockIsPlant = false;
                scratch.blockIsLeaves = false;
                scratch.blockIsFrost = false;
                scratch.blockIsThin = false;
                scratch.blockIsPane = false;
                // The water round seagrass and kelp stays where it is.
                scratch.windKind = PBRVertexWriter.WIND_NONE;
                scratch.fluidIsWater = fluidState.is(net.minecraft.tags.FluidTags.WATER);
                scratch.fluidIsLava = fluidState.is(net.minecraft.tags.FluidTags.LAVA);
                scratch.waterLit = scratch.fluidIsWater
                    && !region.getFluidState(scratch.waterAbove.setWithOffset(pos, 0, 1, 0)).is(net.minecraft.tags.FluidTags.WATER)
                    && scratch.waterLight.read(region, pos);
                scratch.waterX = SectionPos.sectionRelative(pos.getX());
                scratch.waterZ = SectionPos.sectionRelative(pos.getZ());
                fluidRenderer.tesselate(region, pos, fluidOutput, blockState, fluidState);
                scratch.blockIsGlass = isGlass(blockState);
                scratch.blockIsBlend = isBlend(blockState);
                scratch.blockCastScale = EmissionTiles.castScale(blockState);
                scratch.blockCastHue = EmissionTiles.castHue(blockState);
                scratch.blockIsUnlit = (EmissionTiles.isUnlit(blockState) && scratch.blockCastScale == 1.0f) || scratch.dustPower >= 0;
                scratch.blockIsPlant = isPlant(blockState);
                scratch.blockIsLeaves = isLeaves(blockState);
                scratch.blockIsFrost = isFrost(blockState);
                scratch.blockIsThin = isThin(blockState);
                scratch.blockIsPane = scratch.blockIsGlass && isGlassPane(blockState);
                scratch.windKind = blockWind;
                // Water with water or solid blocks on every side draws no face, and never asks for a writer: when
                // that is the first fluid of the section there is none yet, and the whole section failed to build.
                if (scratch.currentWriter() != null) {
                    scratch.currentWriter().computeQuadNormals(false).unshadeQuads(null).water(false).lava(false)
                        .waterLight(null, 0, 0)
                        .albedoEmission(0.0f);
                }
            }

            if (blockState.getRenderShape() == RenderShape.MODEL) {
                scratch.dropInwardFaces = blockState.is(Blocks.POWDER_SNOW);
                scratch.wallTorch = blockState.is(Blocks.REDSTONE_WALL_TORCH);
                scratch.torchHalo = blockState.is(Blocks.REDSTONE_TORCH) || scratch.wallTorch;
                scratch.collectPanel = blockState.is(BlockTags.DOORS) || blockState.is(BlockTags.TRAPDOORS);
                scratch.collectFrost = glassFrost && scratch.blockIsGlass && snowsAt(minecraft, pos);
                scratch.panelQuads.clear();
                java.util.Arrays.fill(scratch.facesSeen, 0);
                int sx = SectionPos.sectionRelative(pos.getX());
                int sy = SectionPos.sectionRelative(pos.getY());
                int sz = SectionPos.sectionRelative(pos.getZ());
                var model = minecraft.getModelManager().getBlockStateModelSet().get(blockState);
                // A model that draws itself through the loader's rendering API (Fabric's) goes through it; vanilla's
                // renderer would only see the quads it keeps for the item, or none.
                if (!com.g2806.radiante.platform.RadiantePlatform.INSTANCE.tesselateModdedBlock(quadOutput, sx, sy,
                        sz, region, pos, blockState, model, blockState.getSeed(pos))) {
                    blockRenderer.tesselateBlock(quadOutput, sx, sy, sz, region, pos, blockState, model,
                        blockState.getSeed(pos));
                }
                if (pointLights && BedrockPointLights.hasLight(blockState.getBlock())) {
                    BedrockPointLights.emit(blockState, sx, sy, sz, scratch.pointLightWriter(atlasId));
                }
                if (scratch.collectPanel && !scratch.panelQuads.isEmpty()) {
                    CutoutWalls.emit(scratch.panelQuads, sx, sy, sz,
                        scratch.writer(scratch.panelQuads.get(0).materialInfo().layer(), atlasId));
                }
                if (scratch.collectFrost && !scratch.panelQuads.isEmpty()) {
                    var snow = snowSprite(minecraft);
                    if (snow != null) {
                        // Squares over the glass that show as the snow grows them (GlassFrost): none of the glass's
                        // own flags, and not in the solid layer, whose geometry no ray asks about.
                        PBRVertexWriter frostWriter = scratch.writer(ChunkSectionLayer.CUTOUT, atlasId).glass(false)
                            .glassPane(false, false, false).blend(false)
                            .alphaMode(PBRVertexWriter.ALPHA_MODE_GLASS_FROST);
                        GlassFrost.emit(scratch.panelQuads, region, pos, sx, sy, sz,
                            scratch.blockIsPane ? seamlessPanes : seamlessBlocks, scratch.blockIsPane, snow,
                            frostWriter);
                    }
                    scratch.collectFrost = false;
                }
            } else if (blockState.is(Blocks.LIGHT)) {
                // The light block has no model to draw, only its light (BedrockPointLights), and with Bedrock
                // materials off no glowing texels either: its point light is its only source either way (#82).
                BedrockPointLights.emit(blockState, SectionPos.sectionRelative(pos.getX()),
                    SectionPos.sectionRelative(pos.getY()), SectionPos.sectionRelative(pos.getZ()),
                    scratch.pointLightWriter(atlasId));
            }
        }

        boolean uploaded = false;
        GRID_LOCK.readLock().lock();
        try {
            // A section compiled for the previous world would land in a slot of the new grid, and one compiled for
            // a slot that has since been relocated would put the old area back.
            if (buildGeneration == generation && ownsSlot(slot, sectionNode) && isLatestBuild(sectionNode, sequence)) {
                upload(slot, sectionNode, sequence, origin, scratch, atlasId, important);
                uploaded = true;
            }
        } finally {
            GRID_LOCK.readLock().unlock();
        }
        if (uploaded) {
            synchronized (compiledSections) {
                compiledSections.add(sectionNode);
                dirtyColumns.add(columnOf(sectionNode));
            }
        }
    }

    /**
     * Powder snow's model is a shell of paper thin boxes, each drawing an outward face and an inward one 0.002 of a
     * block behind it with mirrored UVs. Traced, the two break up into large triangles of mismatched texture across
     * the surface. The inward faces only show from inside the block, where the powder snow fog covers everything.
     */
    static boolean facesInward(BakedQuad quad) {
        Vector3fc corner = quad.position0();
        Direction direction = quad.direction();
        return direction.getStepX() * (corner.x() - 0.5f) + direction.getStepY() * (corner.y() - 0.5f)
            + direction.getStepZ() * (corner.z() - 0.5f) < 0.0f;
    }

    /** How many sections the renderer holds geometry for. Minecraft's own count reads zero while it is off. */
    public static int compiledSectionCount() {
        synchronized (compiledSections) {
            return compiledSections.size();
        }
    }

    /**
     * True when the builders have caught up, which is what {@code LevelRenderer.hasRenderedAllSections} reports
     * for Minecraft's own terrain. Only the builds actually in flight count: sections waiting to be looked at
     * again trickle in the whole time a world is open, and waiting for that list to empty would be waiting for
     * something that never happens.
     */
    public static boolean hasBuiltEverything() {
        return pendingBuilds.get() == 0;
    }

    /** True once the section covering this position has been handed to the renderer. */
    public static boolean isSectionReady(BlockPos pos) {
        return isSectionReady(SectionPos.asLong(pos));
    }

    /** Whether the renderer has built any section of this chunk column yet. */
    public static boolean isColumnBuilt(int chunkX, int chunkZ) {
        // Built from the bottom up to sea level at least, with nothing missing below the highest section built.
        // Any one section built used to count: the sea floor came in before the water above it, and the far
        // terrain standing in was dropped too soon, leaving a ring of bare, dark sea floor round the loaded area.
        int seaSection = SectionPos.blockToSectionCoord(63);
        synchronized (compiledSections) {
            int highest = Integer.MIN_VALUE;
            for (int y = minSectionY + gridSizeY - 1; y >= minSectionY; y--) {
                if (compiledSections.contains(SectionPos.asLong(chunkX, y, chunkZ))) {
                    highest = y;
                    break;
                }
            }
            if (highest < Math.min(seaSection, minSectionY + gridSizeY - 1)) {
                return false;
            }
            for (int y = minSectionY; y < highest; y++) {
                if (!compiledSections.contains(SectionPos.asLong(chunkX, y, chunkZ))) {
                    return false;
                }
            }
            return true;
        }
    }

    static long columnKey(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
    }

    static long columnOf(long sectionNode) {
        return columnKey(SectionPos.x(sectionNode), SectionPos.z(sectionNode));
    }

    /**
     * Sends the renderer the chunk columns round the camera whose terrain is built (see {@link #isColumnBuilt}), so
     * it hides Distant Horizons terrain there per ray. The far terrain is never remeshed for
     * chunks loading in and out, which is what left it lagging behind (holes, or both drawn) when moving fast. Only
     * the columns whose sections changed are looked at again.
     */
    public static void updateLodCoverage(int cameraChunkX, int cameraChunkZ) {
        int size = Math.min(gridSizeXZ + 2, 256);
        if (size <= 2) {
            return;
        }
        int originX = cameraChunkX - size / 2;
        int originZ = cameraChunkZ - size / 2;
        int[] words;
        synchronized (compiledSections) {
            if (!dirtyColumns.isEmpty()) {
                LongIterator iterator = dirtyColumns.iterator();
                while (iterator.hasNext()) {
                    long column = iterator.nextLong();
                    boolean built = isColumnBuilt((int) (column >> 32), (int) column);
                    coverageDirty |= built ? builtColumns.add(column) : builtColumns.remove(column);
                }
                dirtyColumns.clear();
            }
            if (!coverageDirty && originX == coverageOriginX && originZ == coverageOriginZ && size == coverageSize) {
                return;
            }
            coverageDirty = false;
            coverageOriginX = originX;
            coverageOriginZ = originZ;
            coverageSize = size;
            words = new int[(size * size + 31) / 32];
            for (int z = 0; z < size; z++) {
                for (int x = 0; x < size; x++) {
                    if (builtColumns.contains(columnKey(originX + x, originZ + z))) {
                        int bit = z * size + x;
                        words[bit >>> 5] |= 1 << (bit & 31);
                    }
                }
            }
        }
        ChunkProxy.setLodCoverage(originX, originZ, size, words);
    }

    static boolean isSectionReady(long node) {
        synchronized (compiledSections) {
            return compiledSections.contains(node);
        }
    }

    /**
     * Sections near the player are built by the renderer inside the current frame, which reads the vertex data
     * uploaded earlier in that same frame. Handing them over from a builder thread in the middle of a frame lets the
     * acceleration structure be built from buffers that were never filled, so they are applied on the render thread
     * before the frame is recorded.
     */
    static final ConcurrentLinkedQueue<SectionUpload> IMPORTANT_UPLOADS = new ConcurrentLinkedQueue<>();

    record SectionUpload(int generation, long sectionNode, int sequence, int slot, BlockPos origin, int[] geometryTypes, String[] names,
        int atlasId, int[] vertexCounts, long[] vertices) {

        void apply() {
            applyWith(true);
        }

        void applyAsync() {
            applyWith(false);
        }

        private void applyWith(boolean important) {
            submitGeometry(this.slot, this.origin, this.geometryTypes, this.names, this.atlasId, this.vertexCounts,
                this.vertices, important);
        }

        void free() {
            for (long address : this.vertices) {
                MemoryUtil.nmemFree(address);
            }
        }
    }

    /** Applies near-player section rebuilds; call on the render thread before the renderer records a frame. */
    public static void applyImportantUploads() {
        SectionUpload upload;
        while ((upload = IMPORTANT_UPLOADS.poll()) != null) {
            try {
                if (upload.generation() == generation && ownsSlot(upload.slot(), upload.sectionNode())
                    && isLatestBuild(upload.sectionNode(), upload.sequence())) {
                    upload.apply();
                }
            } finally {
                upload.free();
            }
        }
    }

    static void upload(int slot, long sectionNode, int sequence, BlockPos origin,
        SectionCompileScratch scratch, int atlasId, boolean important) {
        List<ChunkSectionLayer> layers = new ArrayList<>();
        List<PBRVertexWriter> layerWriters = new ArrayList<>();
        for (EnumMap<ChunkSectionLayer, PBRVertexWriter> writers
            : List.of(scratch.writers, scratch.unlitWriters, scratch.glowWriters)) {
            for (Map.Entry<ChunkSectionLayer, PBRVertexWriter> entry : writers.entrySet()) {
                entry.getValue().finish();
                if (entry.getValue().vertexCount() > 0) {
                    layers.add(entry.getKey());
                    layerWriters.add(entry.getValue());
                }
            }
        }
        // The point light markers, a geometry of their own (BedrockPointLights): never hit, only read for lights.
        if (scratch.pointLightWriter != null && scratch.pointLightWriter.vertexCount() > 0) {
            scratch.pointLightWriter.finish();
            layers.add(ChunkSectionLayer.TRANSLUCENT);
            layerWriters.add(scratch.pointLightWriter);
        }

        if (layers.isEmpty()) {
            ChunkProxy.invalidateSingle(slot);
            return;
        }

        int count = layers.size();
        int[] geometryTypes = new int[count];
        String[] names = new String[count];
        int[] vertexCounts = new int[count];
        long[] vertices = new long[count];
        for (int i = 0; i < count; i++) {
            ChunkSectionLayer layer = layers.get(i);
            PBRVertexWriter writer = layerWriters.get(i);
            geometryTypes[i] = layer == ChunkSectionLayer.SOLID ? GEOMETRY_TYPE_WORLD_SOLID
                : GEOMETRY_TYPE_WORLD_TRANSPARENT;
            names[i] = layer.label();
            vertexCounts[i] = writer.vertexCount();
            long size = (long) writer.vertexCount() * PBRVertexWriter.STRIDE;
            vertices[i] = MemoryUtil.nmemAllocChecked(size);
            MemoryUtil.memCopy(writer.address(), vertices[i], size);
        }

        SectionUpload sectionUpload = new SectionUpload(generation, sectionNode, sequence, slot, origin, geometryTypes, names, atlasId,
            vertexCounts, vertices);
        if (important) {
            IMPORTANT_UPLOADS.add(sectionUpload);
            return;
        }

        try {
            sectionUpload.applyAsync();
        } finally {
            sectionUpload.free();
        }
    }

    static final class SectionCompileScratch {

        private final EnumMap<ChunkSectionLayer, PBRVertexWriter> writers = new EnumMap<>(ChunkSectionLayer.class);
        /**
         * The same for the unlit states of light blocks (see blockIsUnlit), kept apart so that every geometry carries
         * one set of flags: the compact layout the native side packs terrain into needs that.
         */
        private final EnumMap<ChunkSectionLayer, PBRVertexWriter> unlitWriters =
            new EnumMap<>(ChunkSectionLayer.class);
        /** Powered redstone dust (see glowWriter), apart for the same reason. */
        private final EnumMap<ChunkSectionLayer, PBRVertexWriter> glowWriters =
            new EnumMap<>(ChunkSectionLayer.class);
        /** The power of the redstone dust being written, or -1 when the block is not dust; see RedstoneGlow. */
        private int dustPower = -1;
        /** The markers of Bedrock's point lights (BedrockPointLights), apart from any surface. */
        private PBRVertexWriter pointLightWriter;
        private ModelBlockRenderer blockRenderer;
        private FluidRenderer fluidRenderer;
        private Object fluidModels;
        private PBRVertexWriter current;
        private boolean dropInwardFaces;
        /** The block being written is a redstone torch, whose halo is seen through; see BlockKinds.isTorchHalo. */
        private boolean torchHalo;
        /** It is the wall torch, whose halo is painted with a texel a Bedrock texture leaves clear. */
        private boolean wallTorch;
        /**
         * Per face direction, the faces this block has written so far: how many, and each one's plane and extent on
         * that plane (see stackedOnEarlierFace). A block has few faces per direction; past FACES_KEPT the rest are
         * compared with the first ones only.
         */
        private final int[] facesSeen = new int[6];
        private final float[] faceBounds = new float[6 * FACES_KEPT * 5];

        /**
         * Whether this quad lies on a face this block has already written, over part of it (a layer drawn on that
         * face), and records it for the quads after it.
         */
        boolean stackedOnEarlierFace(BakedQuad quad) {
            Direction face = quad.direction();
            int faceIndex = face.ordinal();
            Vector3fc p0 = quad.position0();
            float plane = face.getStepX() * p0.x() + face.getStepY() * p0.y() + face.getStepZ() * p0.z();
            // Its extent on the two axes along the face.
            Direction.Axis axis = face.getAxis();
            float uMin = Float.MAX_VALUE;
            float uMax = -Float.MAX_VALUE;
            float vMin = Float.MAX_VALUE;
            float vMax = -Float.MAX_VALUE;
            for (int corner = 0; corner < 4; corner++) {
                Vector3fc p = corner == 0 ? p0 : corner == 1 ? quad.position1()
                    : corner == 2 ? quad.position2() : quad.position3();
                float u = axis == Direction.Axis.X ? p.y() : p.x();
                float v = axis == Direction.Axis.Z ? p.y() : p.z();
                uMin = Math.min(uMin, u);
                uMax = Math.max(uMax, u);
                vMin = Math.min(vMin, v);
                vMax = Math.max(vMax, v);
            }
            int seen = this.facesSeen[faceIndex];
            int base = faceIndex * FACES_KEPT * 5;
            boolean stacked = false;
            for (int i = 0; i < Math.min(seen, FACES_KEPT) && !stacked; i++) {
                int at = base + i * 5;
                float[] b = this.faceBounds;
                stacked = Math.abs(b[at] - plane) < 1.0E-4f
                    && Math.min(uMax, b[at + 2]) - Math.max(uMin, b[at + 1]) > 1.0E-4f
                    && Math.min(vMax, b[at + 4]) - Math.max(vMin, b[at + 3]) > 1.0E-4f;
            }
            if (seen < FACES_KEPT) {
                int at = base + seen * 5;
                this.faceBounds[at] = plane;
                this.faceBounds[at + 1] = uMin;
                this.faceBounds[at + 2] = uMax;
                this.faceBounds[at + 3] = vMin;
                this.faceBounds[at + 4] = vMax;
            }
            this.facesSeen[faceIndex] = seen + 1;
            return stacked;
        }
        private boolean collectPanel;
        private boolean fluidIsWater;
        private boolean fluidIsLava;
        /** The light on top of the water being written, where it is not the same all over; see WaterLight. */
        private final WaterLight waterLight = new WaterLight();
        private final BlockPos.MutableBlockPos waterAbove = new BlockPos.MutableBlockPos();
        private boolean waterLit;
        private int waterX;
        private int waterZ;
        /** The block being written is glass or a glass pane; see PBRVertexWriter.glass. */
        private boolean blockIsGlass;
        /** The block being written is ice, slime or honey; see PBRVertexWriter.blend. */
        private boolean blockIsBlend;
        /** The block being written is a light block in a state that gives no light; see PBRVertexWriter.unlit. */
        private boolean blockIsUnlit;
        float blockCastScale = 1.0f;
        com.g2806.radiante.client.option.EmissionColor blockCastHue = com.g2806.radiante.client.option.EmissionColor.WHITE;
        private boolean blockIsPlant;
        /** How the block being written sways in the wind; see setWind and PBRVertexWriter.wind. */
        int windKind = PBRVertexWriter.WIND_NONE;
        float windBaseY;
        float windRise;
        float windScale;
        int windColumn;
        /** The block being written is leaves; see PBRVertexWriter.leaves. */
        private boolean blockIsLeaves;
        /** The block being written is ice or snow; see PBRVertexWriter.frost. */
        private boolean blockIsFrost;
        /** The block being written is thin and lets light through; see PBRVertexWriter.thin. */
        private boolean blockIsThin;
        private boolean blockIsPane;
        private boolean paneCapUp;
        private boolean paneCapDown;
        private final List<BakedQuad> panelQuads = new ArrayList<>();
        /** The block's faces are kept for the frost laid on its glass (GlassFrost). */
        boolean collectFrost;

        void reset() {
            for (PBRVertexWriter writer : this.writers.values()) {
                writer.reset();
            }
            for (PBRVertexWriter writer : this.unlitWriters.values()) {
                writer.reset();
            }
            for (PBRVertexWriter writer : this.glowWriters.values()) {
                writer.reset();
            }
            if (this.pointLightWriter != null) {
                this.pointLightWriter.reset();
            }
        }

        void close() {
            for (var kind : List.of(this.writers, this.unlitWriters, this.glowWriters)) {
                kind.values().forEach(PBRVertexWriter::close);
                kind.clear();
            }
            if (this.pointLightWriter != null) {
                this.pointLightWriter.close();
                this.pointLightWriter = null;
            }
            this.current = null;
        }

        PBRVertexWriter pointLightWriter(int atlasId) {
            if (this.pointLightWriter == null) {
                this.pointLightWriter = new PBRVertexWriter(256);
            }
            return this.pointLightWriter.textureId(atlasId);
        }

        ModelBlockRenderer blockRenderer(Minecraft minecraft) {
            if (this.blockRenderer == null) {
                this.blockRenderer = new ModelBlockRenderer(false, true, minecraft.getBlockColors());
            }
            return this.blockRenderer;
        }

        FluidRenderer fluidRenderer(Minecraft minecraft) {
            // The fluid models hold their sprites. A resource reload builds a new set on a new atlas, and a renderer
            // kept from before drew water with the old atlas coordinates - wherever those now fall, usually nowhere
            // visible, so rebuilt sections lost their water after a pack change.
            Object models = minecraft.getModelManager().getFluidStateModelSet();
            if (this.fluidRenderer == null || models != this.fluidModels) {
                this.fluidRenderer = new FluidRenderer(minecraft.getModelManager().getFluidStateModelSet());
                this.fluidModels = models;
            }
            return this.fluidRenderer;
        }

        PBRVertexWriter writer(ChunkSectionLayer layer, int atlasId) {
            EnumMap<ChunkSectionLayer, PBRVertexWriter> writers = this.blockIsUnlit ? this.unlitWriters : this.writers;
            PBRVertexWriter writer = writers.get(layer);
            if (writer == null) {
                writer = new PBRVertexWriter(4096);
                writers.put(layer, writer);
            }
            writer.textureId(atlasId).alphaMode(alphaModeOf(layer)).coordinate(0).water(false).lava(false).glass(this.blockIsGlass).plant(this.blockIsPlant).leaves(this.blockIsLeaves).frost(this.blockIsFrost)
                .thin(this.blockIsThin).glassPane(this.blockIsPane, this.paneCapUp, this.paneCapDown).blend(this.blockIsBlend)
                .unlit(this.blockIsUnlit).castScale(this.blockCastScale).castHue(this.blockCastHue).wind(this.windKind, this.windBaseY, this.windRise, this.windScale, this.windColumn);
            this.current = writer;
            return writer;
        }

        /**
         * The writer of powered redstone dust's glowing quads: unlit, so no emission map lights them, and a glow light
         * whose glow and cast light the caller sets per quad (RedstoneGlow).
         */
        PBRVertexWriter glowWriter(ChunkSectionLayer layer, int atlasId) {
            PBRVertexWriter writer = this.glowWriters.get(layer);
            if (writer == null) {
                writer = new PBRVertexWriter(1024);
                this.glowWriters.put(layer, writer);
            }
            writer.textureId(atlasId).alphaMode(alphaModeOf(layer)).coordinate(0).water(false).lava(false).glass(false)
                .plant(false).leaves(false).frost(false).thin(false).glassPane(false, false, false).blend(false).unlit(true).glowLight(true)
                .wind(PBRVertexWriter.WIND_NONE, 0.0f, 0.0f, 0.0f, 0);
            this.current = writer;
            return writer;
        }

        PBRVertexWriter currentWriter() {
            return this.current;
        }

        private static int alphaModeOf(ChunkSectionLayer layer) {
            return switch (layer) {
                case SOLID -> PBRVertexWriter.ALPHA_MODE_OPAQUE;
                case CUTOUT -> PBRVertexWriter.ALPHA_MODE_CUTOUT;
                case TRANSLUCENT -> PBRVertexWriter.ALPHA_MODE_TRANSPARENT;
            };
        }
    }
}
