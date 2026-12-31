package com.g2806.radiante.client.proxy.vulkan;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import org.lwjgl.system.MemoryUtil;

/**
 * The renderer's copies of Minecraft's textures.
 *
 * <p>While the pipeline is built on a worker thread ({@code PipelineCompile}) that build holds the renderer's frame
 * lock, which the calls below take (all but {@link #generateTextureId}). Minecraft creates and fills textures from the
 * render thread all the time - the atlas animations every tick, a font page for every new glyph - and each of those
 * calls used to wait there for the whole build, minutes on a first start, so the window stopped answering and the
 * system called the game "not responding". Meanwhile they are kept here instead, their pixels copied, and handed over
 * in their order once the build is done ({@link #stopDeferring}). An upload into the same place as one still kept
 * replaces it: an animated sprite is written twenty times a second, and only its last frame matters.
 */
public class TextureProxy {

    /** VK_FORMAT_R8_UNORM and VK_FORMAT_R16G16B16A16_SFLOAT; every other format mirrored here has 4 byte texels. */
    private static final int VK_FORMAT_R8_UNORM = 9;
    private static final int VK_FORMAT_R16G16B16A16_SFLOAT = 97;

    /** A call kept while a build runs. */
    private interface Deferred {
        void run();

        /** Frees what the call copied; after it ran, or when it is dropped. */
        default void free() {
        }
    }

    /** Where an upload writes; a later upload to the same place replaces a kept one. */
    private record Place(int id, int level, int x, int y, int width, int height) {
    }

    private static final class Upload implements Deferred {
        final Place place;
        long copy;
        int size;
        int rowPixels;
        int srcOffsetX;

        Upload(Place place) {
            this.place = place;
        }

        @Override
        public void run() {
            if (copy != 0L) {
                queueUploadNative(copy, size, rowPixels, place.id, srcOffsetX, 0, place.x, place.y, place.width,
                    place.height, place.level);
            }
        }

        @Override
        public void free() {
            if (copy != 0L) {
                MemoryUtil.nmemFree(copy);
                copy = 0L;
            }
        }
    }

    private static final ArrayDeque<Deferred> DEFERRED = new ArrayDeque<>();
    private static final Map<Place, Upload> UPLOADS = new HashMap<>();
    /** Bytes per texel of each image, from the format it was made with; 4 when unknown. */
    private static final Int2IntOpenHashMap TEXEL_BYTES = new Int2IntOpenHashMap();
    private static boolean deferring;
    private static long deferredBytes;
    private static int deferredCalls;

    /** From now on calls are kept until {@link #stopDeferring()}. */
    public static synchronized void startDeferring() {
        deferring = true;
    }

    /**
     * Hands the kept calls to the renderer in their order, once the build that holds its frame lock is done; returns
     * how many there were.
     */
    public static synchronized int stopDeferring() {
        deferring = false;
        int calls = deferredCalls;
        while (!DEFERRED.isEmpty()) {
            Deferred call = DEFERRED.poll();
            try {
                call.run();
            } finally {
                call.free();
            }
        }
        UPLOADS.clear();
        deferredBytes = 0;
        deferredCalls = 0;
        return calls;
    }

    /** Bytes of pixels kept so far, for the log. */
    public static synchronized long deferredBytes() {
        return deferredBytes;
    }

    private static void keep(Deferred call) {
        DEFERRED.add(call);
        deferredCalls++;
    }

    /** Only allocates an id, without the frame lock: answered at once even while a build runs. */
    public synchronized static native int generateTextureId();

    /**
     * The sky a resource pack draws (PackSky): the source of the compute shader that draws it, and the texture its faces go
     * into. It is compiled on a thread of its own; {@link #packSkyState} says how far that is.
     */
    public static void setPackSky(String source, int textureId, int pixels) {
        setPackSkyNative(source, textureId, pixels);
    }

    private static native void setPackSkyNative(String source, int textureId, int pixels);

    /** 0 none, 1 being compiled, 2 ready, 3 failed for {@link #packSkyError}. */
    public static native int packSkyState();

    public static native String packSkyError();

    /**
     * What the next frame's faces are filled from ({@code work}, as the shader has it: 0 the function, 2 Minecraft's picture,
     * -1 no sky of a pack's), what the function is called with - the signal, the seconds, the fog's colour - and Minecraft's
     * image with the picture, RGBA8 and of the faces' size, or 0 when the faces have it already.
     */
    public static native void packSkyFrame(int work, float signal, float seconds, float red, float green, float blue,
        long picture);

    public static void prepareImage(int id, int mipLevels, int width, int height, int format) {
        prepareImage(id, mipLevels, width, height, format, 0);
    }

    /**
     * An image for a texture of the given size and mip count, kept without its first {@code droppedLevels} levels:
     * uploads keep addressing the full texture's levels, and those into a dropped level are left out (see
     * TracedTextureDetail). The tracer reads it by normalised coordinates, so only its detail changes.
     */
    public static synchronized void prepareImage(int id, int mipLevels, int width, int height, int format,
        int droppedLevels) {
        TEXEL_BYTES.put(id, format == VK_FORMAT_R8_UNORM ? 1 : format == VK_FORMAT_R16G16B16A16_SFLOAT ? 8 : 4);
        if (!deferring) {
            prepareImageNative(id, mipLevels, width, height, format, droppedLevels);
            return;
        }
        // A new image drops the uploads kept for the one it replaces, as the renderer drops the copies queued for it.
        for (Iterator<Map.Entry<Place, Upload>> it = UPLOADS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Place, Upload> entry = it.next();
            if (entry.getKey().id == id) {
                Upload upload = entry.getValue();
                deferredBytes -= upload.size;
                upload.free();
                it.remove();
            }
        }
        keep(() -> prepareImageNative(id, mipLevels, width, height, format, droppedLevels));
    }

    private static native void prepareImageNative(int id, int mipLevels, int width, int height, int format,
        int droppedLevels);

    public static synchronized void setFilter(int id, int samplingMode, int mipmapMode) {
        if (!deferring) {
            setFilterNative(id, samplingMode, mipmapMode);
            return;
        }
        keep(() -> setFilterNative(id, samplingMode, mipmapMode));
    }

    private static native void setFilterNative(int id, int samplingMode, int mipmapMode);

    /**
     * Copies {@code width} x {@code height} texels from rows of {@code srcRowPixels} texels (0: as wide as the copy),
     * starting at {@code srcOffsetX, srcOffsetY} of the source, into mip {@code level} of texture {@code dstId}.
     */
    public static synchronized void queueUpload(long srcPointer, int srcSizeInBytes, int srcRowPixels, int dstId,
        int srcOffsetX, int srcOffsetY, int dstOffsetX, int dstOffsetY, int width, int height, int level) {
        if (!deferring) {
            queueUploadNative(srcPointer, srcSizeInBytes, srcRowPixels, dstId, srcOffsetX, srcOffsetY, dstOffsetX,
                dstOffsetY, width, height, level);
            return;
        }
        if (srcPointer == 0L || srcSizeInBytes <= 0 || width <= 0 || height <= 0 || srcOffsetX < 0
            || srcOffsetY < 0) {
            return;
        }
        // Only the texels the copy reads are kept, from the start of its first row on, as the renderer stages them:
        // the source of a glyph is its whole sheet.
        long texel = TEXEL_BYTES.getOrDefault(dstId, 4);
        long rowPixels = srcRowPixels != 0 ? srcRowPixels : width;
        long skipped = srcOffsetY * rowPixels * texel;
        long read = ((long) srcOffsetX + (height - 1L) * rowPixels + width) * texel;
        if (skipped >= srcSizeInBytes) {
            return;
        }
        // A source shorter than that is handed on as it is; the renderer drops an upload that reads past its end.
        int size = (int) Math.min(read, srcSizeInBytes - skipped);

        Place place = new Place(dstId, level, dstOffsetX, dstOffsetY, width, height);
        Upload upload = UPLOADS.get(place);
        if (upload == null) {
            upload = new Upload(place);
            UPLOADS.put(place, upload);
            keep(upload);
        } else {
            deferredBytes -= upload.size;
            upload.free();
        }
        upload.copy = MemoryUtil.nmemAlloc(size);
        if (upload.copy == 0L) {
            return;
        }
        MemoryUtil.memCopy(srcPointer + skipped, upload.copy, size);
        upload.size = size;
        upload.rowPixels = (int) rowPixels;
        upload.srcOffsetX = srcOffsetX;
        deferredBytes += size;
    }

    private static native void queueUploadNative(long srcPointer,
        int srcSizeInBytes,
        int srcRowPixels,
        int dstId,
        int srcOffsetX,
        int srcOffsetY,
        int dstOffsetX,
        int dstOffsetY,
        int width,
        int height,
        int level);

    /**
     * The block atlas is about to be mirrored: its full-size uploads from here on are the coverage the renderer bakes
     * the opacity micromaps of cut-out terrain from. Kept in line with the uploads while a build runs.
     */
    public static synchronized void beginCutoutCoverage(int id, int width, int height) {
        if (!deferring) {
            beginCutoutCoverageNative(id, width, height);
            return;
        }
        keep(() -> beginCutoutCoverageNative(id, width, height));
    }

    private static native void beginCutoutCoverageNative(int id, int width, int height);

    /** The mirror is complete. {@code animatedRects} holds x, y, width and height of each animated sprite. */
    public static synchronized void finishCutoutCoverage(int id, int[] animatedRects) {
        if (!deferring) {
            finishCutoutCoverageNative(id, animatedRects);
            return;
        }
        int[] rects = animatedRects != null ? animatedRects.clone() : null;
        keep(() -> finishCutoutCoverageNative(id, rects));
    }

    private static native void finishCutoutCoverageNative(int id, int[] animatedRects);

    // Takes only the renderer's texture lock, never the frame lock: not kept while a build runs.
    private static native void uploadEmissionTileNative(int textureId, long tileKey, long cellsPtr, int cellCount);

    /** Uploads emitter cells: 8 floats each (u0, v0, u1, v1, emission, red, green, blue) in atlas UV space. */
    public static void uploadEmissionTile(int textureId, long tileKey, long cellsPtr, int cellCount) {
        uploadEmissionTileNative(textureId, tileKey, cellsPtr, cellCount);
    }

    /** Registers the block emitters again the next frame, for example after emission collection is turned on. */
    public static void flushEmissionTiles() {
        com.g2806.radiante.client.render.EmissionTiles.invalidate();
    }
}
