package com.g2806.radiante.client.render;

import com.g2806.radiante.client.proxy.vulkan.TextureProxy;
import com.g2806.radiante.compat.VersionCompat;
import com.g2806.radiante.mixin.texture.TextureAtlasAccessor;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.system.MemoryUtil;

/**
 * Stitches the PBR maps a resource pack ships next to its textures onto atlases that match the block atlas, so the
 * ray tracer can read roughness, metalness, emission and surface normals per texel. This is the LabPBR layout every
 * shader pack uses: "_s" carries roughness, metalness and emission, "_n" carries the normal plus ambient occlusion
 * and height. Textures without these files keep their neutral defaults and look exactly as before.
 */
public final class PbrAtlases {

    /** A normal map of all zeroes reads as "no map"; the alpha keeps the height at its neutral value. */
    static final int NORMAL_DEFAULT = 0xFF000000;
    private static final int SPECULAR_DEFAULT = 0x00000000;

    private static int specularTextureId = -1;
    private static int normalTextureId = -1;
    private static int rawMerTextureId = -1;
    private static boolean hasRawMer;
    private static int atlasId = -1;
    private static int spriteCount;

    private PbrAtlases() {
    }

    public static void invalidate() {
        atlasId = -1;
        spriteCount = 0;
        hasRawMer = false;
    }

    /** The specular map stitched for this atlas, or -1 when the pack ships none. */
    public static int specularTextureFor(int albedoTextureId) {
        return albedoTextureId == atlasId && spriteCount > 0 ? specularTextureId : -1;
    }

    public static int rawMerTextureFor(int albedoTextureId) {
        return albedoTextureId == atlasId && hasRawMer ? rawMerTextureId : -1;
    }

    /** The normal map stitched for this atlas, or -1 when the pack ships none. */
    public static int normalTextureFor(int albedoTextureId) {
        return albedoTextureId == atlasId && spriteCount > 0 ? normalTextureId : -1;
    }

    /**
     * Builds both maps for an atlas. Returns the number of sprites a map was found for, zero when the pack ships
     * none, in which case nothing is uploaded and the renderer keeps its own generated emission.
     */
    public static int build(Minecraft minecraft, TextureAtlas atlas, int albedoTextureId,
        @org.jetbrains.annotations.Nullable ByteBuffer specularSeed) {
        Map<Identifier, TextureAtlasSprite> sprites = ((TextureAtlasAccessor) (Object) atlas).radiante$texturesByName();
        if (sprites.isEmpty()) {
            return 0;
        }

        int width = VersionCompat.gpuTexture(atlas).getWidth(0);
        int height = VersionCompat.gpuTexture(atlas).getHeight(0);
        int mipLevels = VersionCompat.gpuTexture(atlas).getMipLevels();
        ResourceManager resources = minecraft.getResourceManager();
        forgetAnimations();

        // Emission Radiante derived from the albedo comes in as the seed, so a block whose map nobody authored -
        // a lit redstone lamp, say - keeps the glow that was worked out for it, and an authored map simply writes
        // over its own texels. Without this a single authored map anywhere turned the derived emission off for
        // every block at once, which is what left redstone lamps dark with vanilla textures.
        ByteBuffer specular = specularSeed != null ? specularSeed : fill(width, height, SPECULAR_DEFAULT);
        boolean ownsSpecular = specularSeed == null;
        ByteBuffer normal = fill(width, height, NORMAL_DEFAULT);
        ByteBuffer rawMer = null;
        hasRawMer = false;
        int found = 0;
        EmissionTiles.beginAuthoredEmission();
        Map<String, Integer> packHeights = packHeights(resources);
        // Only with no Bedrock pack at all: one that leaves a light block out means it to glow as Radiante works out.
        boolean defaults = BedrockDefaults.emissionActive() && resources.listResources("bedrock_mer",
            id -> id.getNamespace().equals("radiante") && id.getPath().endsWith(".png")).isEmpty();
        try {
            for (Map.Entry<Identifier, TextureAtlasSprite> entry : sprites.entrySet()) {
                if (isPackMap(sprites, entry.getKey())) {
                    continue;
                }
                Optional<Resource> raw = rawMerResource(resources, entry.getKey(), packHeights);
                boolean merStitched = false;
                if (raw.isPresent()) {
                    if (rawMer == null) { rawMer = fill(width, height, 0); }
                    merStitched = stitchResource(raw.get(), entry.getValue(), rawMer, width, height, true, true);
                    hasRawMer |= merStitched;
                    if (merStitched) {
                        EmissionMaps.softenMer(entry.getValue(), rawMer, width, height);
                        EmissionTiles.uploadFromMer(albedoTextureId, entry.getValue(), rawMer, width, height);
                        EmissionMaps.dropHiddenGlow(entry.getValue(), rawMer, width, height);
                    }
                } else if (defaults && EmissionTiles.isLightSprite(entry.getValue())
                    && BedrockDefaults.glow(entry.getKey()) != null && coversVanilla(resources, entry.getKey())) {
                    // No Bedrock pack covers this light block: it takes Radiante's built-in Bedrock RTX
                    // glow, through the very path a pack's MER map takes.
                    if (rawMer == null) { rawMer = fill(width, height, 0); }
                    EmissionMaps.defaultMer(entry.getValue(), BedrockDefaults.glow(entry.getKey()), specular, rawMer,
                        width, height);
                    hasRawMer = true;
                    EmissionMaps.softenMer(entry.getValue(), rawMer, width, height);
                    EmissionTiles.uploadFromMer(albedoTextureId, entry.getValue(), rawMer, width, height);
                }
                boolean animated = entry.getValue().isAnimated() && !merStitched;
                int[] unstitched = animated ? region(specular, entry.getValue(), width) : null;
                byte[] derivedGlow = EmissionMaps.derivedGlow(entry.getValue(), specular, width, height);
                boolean any = stitch(resources, entry.getKey(), entry.getValue(), "_s", specular, width, height);
                if (any) {
                    // Radiante's own maps are for showing: a light block's light stays the calibrated one, and only a block
                    // with no light level, or too weak a one, casts from them.
                    if (!merStitched && (EmissionTiles.castsFromEmissiveMap(entry.getValue())
                        || !isOwnSpecular(resources, entry.getKey()))) {
                        EmissionTiles.uploadFromLabPbr(albedoTextureId, entry.getValue(), specular, width, height);
                    }
                    EmissionMaps.keepSetGlow(entry.getValue(), specular, width, height);
                    EmissionMaps.keepVisibleGlow(entry.getValue(), specular, derivedGlow, width, height);
                    EmissionMaps.softenSpecular(entry.getValue(), specular, width, height);
                    EmissionMaps.dropHiddenSpecularGlow(entry.getValue(), specular, width, height);
                }
                any |= stitch(resources, entry.getKey(), entry.getValue(), "_n", normal, width, height);
                if (any) {
                    found++;
                    if (animated) {
                        animate(resources, entry.getKey(), entry.getValue(), specular, unstitched, normal, width,
                            height, mipLevels);
                    }
                }
            }

            if (found == 0 && !hasRawMer) {
                return 0;
            }

            // At the colours' traced detail (TracedTextureDetail).
            int dropped = TracedTextureDetail.droppedFor(albedoTextureId);
            specularTextureId = upload(specularTextureId, specular, width, height, mipLevels, dropped, MIPS_SPECULAR);
            normalTextureId = upload(normalTextureId, normal, width, height, mipLevels, dropped, MIPS_NORMAL);
            if (hasRawMer) {
                rawMerTextureId = upload(rawMerTextureId, rawMer, width, height, mipLevels, dropped, MIPS_POINT);
            }
        } finally {
            if (ownsSpecular) {
                MemoryUtil.memFree(specular);
            }
            MemoryUtil.memFree(normal);
            if (rawMer != null) { MemoryUtil.memFree(rawMer); }
        }

        atlasId = albedoTextureId;
        spriteCount = Math.max(found, hasRawMer ? 1 : 0);
        if (com.g2806.radiante.client.option.Options.debugLogging) {
            RadianteRenderer.LOGGER.info("Stitched PBR maps for {} of {} sprites", found, sprites.size());
        }
        return spriteCount;
    }

    /**
     * True for a sprite that is itself one of a pack's PBR maps. Minecraft 26.3 builds the block atlas from a
     * directory source, so every PNG under textures/block - "stone_s.png" and "stone_n.png" included - is stitched
     * in as a sprite of its own. Those have to be skipped as bases, but they must not be refused as maps: an
     * earlier version rejected any map that was also a sprite, and with a directory source that is every map a
     * pack ships, so no PBR pack worked at all. Vanilla has no texture named after another with these suffixes.
     */
    static boolean isPackMap(Map<Identifier, TextureAtlasSprite> sprites, Identifier spriteId) {
        return isPackMap(sprites, spriteId, "_e");
    }

    static boolean isPackMap(Map<Identifier, TextureAtlasSprite> sprites, Identifier spriteId, String emissiveSuffix) {
        String path = spriteId.getPath();
        int trim = 0;
        if (path.endsWith("_s") || path.endsWith("_n")) {
            trim = 2;
        } else if (emissiveSuffix != null && !emissiveSuffix.isEmpty() && path.endsWith(emissiveSuffix)
            && path.length() > emissiveSuffix.length()) {
            trim = emissiveSuffix.length();
        }
        if (trim == 0) {
            return false;
        }
        Identifier base = Identifier.fromNamespaceAndPath(spriteId.getNamespace(),
            path.substring(0, path.length() - trim));
        return sprites.containsKey(base);
    }

    static ByteBuffer fill(int width, int height, int value) {
        ByteBuffer buffer = MemoryUtil.memAlloc(width * height * 4);
        for (int i = 0; i < width * height; i++) {
            buffer.putInt(i * 4, value);
        }
        return buffer;
    }

    /**
     * Copies one sprite's map into the atlas. Packs are free to author these at a different resolution than the
     * base texture, and animated textures stack their frames, so only the first frame is read and it is brought to
     * the size the sprite occupies (see stitchResource).
     */
    static boolean stitch(ResourceManager resources, Identifier spriteId, TextureAtlasSprite sprite,
        String suffix, ByteBuffer target, int width, int height) {
        Identifier mapId = Identifier.fromNamespaceAndPath(spriteId.getNamespace(),
            "textures/" + spriteId.getPath() + suffix + ".png");
        Optional<Resource> resource = resources.getResource(mapId);
        if (resource.isEmpty()) {
            return false;
        }

        return stitchResource(resource.get(), sprite, target, width, height, false, suffix.equals("_n"));
    }

    /**
     * Whether a sprite is still vanilla's own: its colour from the game and its specular map, if any, Radiante's
     * built-in one. The built-in glow is for vanilla's light blocks; a Java pack that redraws one, or gives it a
     * material of its own, keeps it.
     */
    private static boolean coversVanilla(ResourceManager resources, Identifier spriteId) {
        Optional<Resource> albedo = resources.getResource(Identifier.fromNamespaceAndPath(spriteId.getNamespace(),
            "textures/" + spriteId.getPath() + ".png"));
        if (albedo.isEmpty() || !albedo.get().sourcePackId().equals("vanilla")) {
            return false;
        }
        Optional<Resource> specular = resources.getResource(Identifier.fromNamespaceAndPath(spriteId.getNamespace(),
            "textures/" + spriteId.getPath() + "_s.png"));
        if (specular.isEmpty()) {
            return true;
        }
        // Radiante's own resources come from its mod's pack, which its icon is in too.
        Optional<Resource> own = resources.getResource(Identifier.fromNamespaceAndPath("radiante", "icon.png"));
        return own.isPresent() && own.get().sourcePackId().equals(specular.get().sourcePackId());
    }

    private static boolean isOwnSpecular(ResourceManager resources, Identifier spriteId) {
        Optional<Resource> specular = resources.getResource(Identifier.fromNamespaceAndPath(spriteId.getNamespace(),
            "textures/" + spriteId.getPath() + "_s.png"));
        Optional<Resource> own = resources.getResource(Identifier.fromNamespaceAndPath("radiante", "icon.png"));
        return specular.isPresent() && own.isPresent() && own.get().sourcePackId().equals(specular.get().sourcePackId());
    }

    /** Where each pack sits in the stack, counted from the bottom, by its id. */
    private static Map<String, Integer> packHeights(ResourceManager resources) {
        Map<String, Integer> heights = new java.util.HashMap<>();
        resources.listPacks().forEach(pack -> heights.put(pack.packId(), heights.size()));
        return heights;
    }

    private static Optional<Resource> rawMerResource(ResourceManager resources, Identifier spriteId,
        Map<String, Integer> packHeights) {
        // Nor for a sprite whose glow Radiante sets itself: radiante-pt's Bedrock RTX look takes emission from
        // the MER as authored, and the eye of ender sat dark again in the light it casts.
        if (!spriteId.getNamespace().equals("minecraft") || !spriteId.getPath().startsWith("block/")
            || EmissionMaps.setsOwnGlow(spriteId)) {
            return Optional.empty();
        }
        Identifier id = Identifier.fromNamespaceAndPath("radiante",
            "bedrock_mer/" + spriteId.getPath().substring("block/".length()) + ".png");
        Optional<Resource> raw = resources.getResource(id);
        Optional<Resource> specular = resources.getResource(Identifier.fromNamespaceAndPath("minecraft",
            "textures/" + spriteId.getPath() + "_s.png"));
        Optional<Resource> albedo = resources.getResource(Identifier.fromNamespaceAndPath("minecraft",
            "textures/" + spriteId.getPath() + ".png"));
        // Never attach a lower pack's MER to a higher pack's replacement material or colour. A colour from below
        // the MER's own pack is another matter: the pack means to keep it. The conversion leaves Java's colour in
        // place where it cannot take Bedrock's (animated lanterns, lava, fire, ice), and the MER belongs on it;
        // refused there, none of those got the material or the light their pack gives them.
        if (raw.isEmpty() || specular.isEmpty()
            || !raw.get().sourcePackId().equals(specular.get().sourcePackId())
            || (albedo.isPresent() && packHeights.getOrDefault(albedo.get().sourcePackId(), -1)
                > packHeights.getOrDefault(raw.get().sourcePackId(), -1))) {
            return Optional.empty();
        }
        return raw;
    }

    /**
     * A map larger than its sprite covers each of the sprite's texels with a block of its own. {@code average}:
     * the texel gets the block's mean (normals, heights, a MER map's plain values). Otherwise it gets the block's
     * middle texel: a LabPBR specular map holds codes (which metal, how porous) that have no mean.
     *
     * <p>Every texel used to get its block's first, corner texel, whatever the rest of the block held. (Bedrock
     * packs do not come here larger: their conversion brings the colour up to the normal map's size.)
     */
    private static boolean stitchResource(Resource resource, TextureAtlasSprite sprite,
        ByteBuffer target, int width, int height, boolean rawMer, boolean average) {
        try (InputStream stream = resource.open(); NativeImage image = NativeImage.read(stream)) {
            stitchFrame(image, sprite, target, width, height, rawMer, average, 0);
            return true;
        } catch (IOException | RuntimeException e) {
            RadianteRenderer.LOGGER.warn("Could not read PBR map from {}", resource.sourcePackId(), e);
            return false;
        }
    }

    /** How tall one frame of a map is, in its own texels: as wide as the map, in the sprite's proportions. */
    private static int frameHeightOf(NativeImage image, TextureAtlasSprite sprite) {
        int frameHeight = Math.max(1, image.getWidth() * sprite.contents().height()
            / Math.max(1, sprite.contents().width()));
        return Math.min(frameHeight, image.getHeight());
    }

    /** One frame of a map (frames stacked downwards, as an animated texture's) brought to the sprite's size. */
    private static void stitchFrame(NativeImage image, TextureAtlasSprite sprite, ByteBuffer target, int width,
        int height, boolean rawMer, boolean average, int frame) {
        {
            int spriteWidth = sprite.contents().width();
            int spriteHeight = sprite.contents().height();
            int frameHeight = frameHeightOf(image, sprite);
            int frameTop = Math.min(frame * frameHeight, image.getHeight() - frameHeight);

            int originX = Math.round(sprite.getU0() * width);
            int originY = Math.round(sprite.getV0() * height);
            for (int y = 0; y < spriteHeight; y++) {
                int sourceY = frameTop + y * frameHeight / spriteHeight;
                int endY = Math.max(sourceY + 1,
                    Math.min(frameTop + frameHeight, frameTop + (y + 1) * frameHeight / spriteHeight));
                for (int x = 0; x < spriteWidth; x++) {
                    int sourceX = x * image.getWidth() / spriteWidth;
                    int endX = Math.max(sourceX + 1, Math.min(image.getWidth(), (x + 1) * image.getWidth() / spriteWidth));
                    int targetX = originX + x;
                    int targetY = originY + y;
                    if (targetX < 0 || targetY < 0 || targetX >= width || targetY >= height) {
                        continue;
                    }
                    int pixel = average ? blockMean(image, sourceX, sourceY, endX, endY)
                        : image.getPixel((sourceX + endX) / 2, (sourceY + endY) / 2);
                    // A raw MER map's alpha is its height map (see BedrockPackConverter.keepRawMer); 0 is kept for
                    // "no Bedrock material", so a texel of one never reads as that.
                    if (rawMer && (pixel >>> 24) == 0) {
                        pixel |= 0xFF000000;
                    }
                    target.putInt(((targetY * width) + targetX) * 4, toRgba(pixel));
                }
            }
        }
    }

    // ---- animated maps: the frames of a map follow the frames of its animated texture (lava, fire, the portal)

    /** Memory the frames of every animated sprite's maps may take at most; past it the rest keep their first. */
    private static final long ANIMATION_BUDGET = 64L * 1024 * 1024;
    private static final int MAX_FRAMES = 128;

    /** One sprite's maps, frame by frame, each frame a buffer per mip level (null for a map it has not). */
    private record AnimatedMaps(int x, int y, int width, int height, ByteBuffer[][] specular, ByteBuffer[][] normal) {
    }

    private static final Map<TextureAtlasSprite, AnimatedMaps> ANIMATED = new java.util.IdentityHashMap<>();
    private static long animationBytes;

    private static void forgetAnimations() {
        for (AnimatedMaps maps : ANIMATED.values()) {
            for (ByteBuffer[][] frames : new ByteBuffer[][][] {maps.specular(), maps.normal()}) {
                if (frames == null) {
                    // The map that has a single frame.
                    continue;
                }
                for (ByteBuffer[] levels : frames) {
                    if (levels == null) {
                        continue;
                    }
                    for (ByteBuffer level : levels) {
                        if (level != null) {
                            MemoryUtil.memFree(level);
                        }
                    }
                }
            }
        }
        ANIMATED.clear();
        animationBytes = 0;
    }

    /**
     * Keeps every frame of an animated sprite's maps, made exactly as the first was (the same glow kept, the same
     * softening), for AnimationMirror to show with the texture's own frame. The atlas keeps the first frame.
     */
    private static void animate(ResourceManager resources, Identifier spriteId, TextureAtlasSprite sprite,
        ByteBuffer specular, int[] unstitched, ByteBuffer normal, int width, int height, int mipLevels) {
        NativeImage specularImage = null;
        NativeImage normalImage = null;
        try {
            specularImage = readMap(resources, spriteId, "_s");
            normalImage = readMap(resources, spriteId, "_n");
            int specularFrames = framesOf(specularImage, sprite);
            int normalFrames = framesOf(normalImage, sprite);
            int frames = Math.min(MAX_FRAMES, Math.max(specularFrames, normalFrames));
            if (frames <= 1) {
                return;
            }
            int spriteWidth = sprite.contents().width();
            int spriteHeight = sprite.contents().height();
            long bytes = (long) frames * spriteWidth * spriteHeight * 4 * 4 / 3
                * ((specularFrames > 1 ? 1 : 0) + (normalFrames > 1 ? 1 : 0));
            if (animationBytes + bytes > ANIMATION_BUDGET) {
                return;
            }
            animationBytes += bytes;
            int[] firstSpecular = region(specular, sprite, width);
            int[] firstNormal = region(normal, sprite, width);
            ByteBuffer[][] specularLevels = specularFrames > 1 ? new ByteBuffer[frames][] : null;
            ByteBuffer[][] normalLevels = normalFrames > 1 ? new ByteBuffer[frames][] : null;
            for (int frame = 0; frame < frames; frame++) {
                if (specularLevels != null) {
                    if (frame > 0) {
                        setRegion(specular, sprite, width, unstitched);
                        byte[] derived = EmissionMaps.derivedGlow(sprite, specular, width, height);
                        stitchFrame(specularImage, sprite, specular, width, height, false, false,
                            frame % specularFrames);
                        EmissionMaps.keepSetGlow(sprite, specular, width, height);
                        EmissionMaps.keepVisibleGlow(sprite, specular, derived, width, height);
                        EmissionMaps.softenSpecular(sprite, specular, width, height);
                    }
                    specularLevels[frame] = levels(frame == 0 ? firstSpecular : region(specular, sprite, width),
                        spriteWidth, spriteHeight, mipLevels, MIPS_SPECULAR);
                }
                if (normalLevels != null) {
                    if (frame > 0) {
                        stitchFrame(normalImage, sprite, normal, width, height, false, true, frame % normalFrames);
                    }
                    normalLevels[frame] = levels(frame == 0 ? firstNormal : region(normal, sprite, width),
                        spriteWidth, spriteHeight, mipLevels, MIPS_NORMAL);
                }
            }
            setRegion(specular, sprite, width, firstSpecular);
            setRegion(normal, sprite, width, firstNormal);
            ANIMATED.put(sprite, new AnimatedMaps(Math.round(sprite.getU0() * width),
                Math.round(sprite.getV0() * height), spriteWidth, spriteHeight, specularLevels, normalLevels));
        } catch (IOException | RuntimeException e) {
            RadianteRenderer.LOGGER.warn("Could not keep the animated PBR maps of {}", spriteId, e);
        } finally {
            if (specularImage != null) {
                specularImage.close();
            }
            if (normalImage != null) {
                normalImage.close();
            }
        }
    }

    /**
     * Shows the frame of an animated sprite's maps that goes with the texture's frame {@code index}; called by
     * AnimationMirror as the block atlas animates.
     */
    static void showFrame(TextureAtlasSprite sprite, int index) {
        AnimatedMaps maps = ANIMATED.get(sprite);
        if (maps == null) {
            return;
        }
        upload(maps, maps.specular(), specularTextureId, index);
        upload(maps, maps.normal(), normalTextureId, index);
    }

    private static void upload(AnimatedMaps maps, ByteBuffer[][] frames, int textureId, int index) {
        if (frames == null || textureId < 0) {
            return;
        }
        ByteBuffer[] levels = frames[Math.floorMod(index, frames.length)];
        for (int level = 0; level < levels.length; level++) {
            int levelWidth = Math.max(1, maps.width() >> level);
            int levelHeight = Math.max(1, maps.height() >> level);
            TextureProxy.queueUpload(MemoryUtil.memAddress(levels[level]), levelWidth * levelHeight * 4, levelWidth,
                textureId, 0, 0, maps.x() >> level, maps.y() >> level, levelWidth, levelHeight, level);
        }
    }

    private static NativeImage readMap(ResourceManager resources, Identifier spriteId, String suffix)
        throws IOException {
        Identifier mapId = Identifier.fromNamespaceAndPath(spriteId.getNamespace(),
            "textures/" + spriteId.getPath() + suffix + ".png");
        Optional<Resource> resource = resources.getResource(mapId);
        if (resource.isEmpty()) {
            return null;
        }
        try (InputStream stream = resource.get().open()) {
            return NativeImage.read(stream);
        }
    }

    private static int framesOf(NativeImage image, TextureAtlasSprite sprite) {
        return image == null ? 0 : Math.max(1, image.getHeight() / frameHeightOf(image, sprite));
    }

    /** A sprite's texels in an atlas map, row by row. */
    private static int[] region(ByteBuffer atlas, TextureAtlasSprite sprite, int atlasWidth) {
        int width = sprite.contents().width();
        int height = sprite.contents().height();
        int originX = Math.round(sprite.getU0() * atlasWidth);
        int originY = Math.round(sprite.getV0() * (atlas.capacity() / 4 / atlasWidth));
        int[] texels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                texels[y * width + x] = atlas.getInt(((originY + y) * atlasWidth + originX + x) * 4);
            }
        }
        return texels;
    }

    private static void setRegion(ByteBuffer atlas, TextureAtlasSprite sprite, int atlasWidth, int[] texels) {
        int width = sprite.contents().width();
        int height = sprite.contents().height();
        int originX = Math.round(sprite.getU0() * atlasWidth);
        int originY = Math.round(sprite.getV0() * (atlas.capacity() / 4 / atlasWidth));
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                atlas.putInt(((originY + y) * atlasWidth + originX + x) * 4, texels[y * width + x]);
            }
        }
    }

    /** A frame's texels and their mip levels, made as upload makes the atlas's. */
    private static ByteBuffer[] levels(int[] texels, int width, int height, int mipLevels, int mips) {
        ByteBuffer[] out = new ByteBuffer[Math.max(1, mipLevels)];
        ByteBuffer current = MemoryUtil.memAlloc(width * height * 4);
        for (int i = 0; i < texels.length; i++) {
            current.putInt(i * 4, texels[i]);
        }
        out[0] = current;
        int levelWidth = width;
        int levelHeight = height;
        for (int level = 1; level < out.length; level++) {
            int nextWidth = Math.max(1, levelWidth / 2);
            int nextHeight = Math.max(1, levelHeight / 2);
            ByteBuffer next = MemoryUtil.memAlloc(nextWidth * nextHeight * 4);
            for (int y = 0; y < nextHeight; y++) {
                for (int x = 0; x < nextWidth; x++) {
                    int[] four = new int[4];
                    for (int i = 0; i < 4; i++) {
                        int sx = Math.min(levelWidth - 1, x * 2 + (i & 1));
                        int sy = Math.min(levelHeight - 1, y * 2 + (i >> 1));
                        four[i] = current.getInt((sy * levelWidth + sx) * 4);
                    }
                    int picked = current.getInt((Math.min(levelHeight - 1, y * 2) * levelWidth
                        + Math.min(levelWidth - 1, x * 2)) * 4);
                    next.putInt((y * nextWidth + x) * 4,
                        mips == MIPS_NORMAL ? averageNormal(four) : averageSpecular(four, picked));
                }
            }
            out[level] = next;
            current = next;
            levelWidth = nextWidth;
            levelHeight = nextHeight;
        }
        return out;
    }

    /** The mean of a block of texels, channel by channel. */
    private static int blockMean(NativeImage image, int x0, int y0, int x1, int y1) {
        if (x1 - x0 == 1 && y1 - y0 == 1) {
            return image.getPixel(x0, y0);
        }
        int[] sum = new int[4];
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int pixel = image.getPixel(x, y);
                sum[0] += (pixel >>> 24) & 0xFF;
                sum[1] += (pixel >>> 16) & 0xFF;
                sum[2] += (pixel >>> 8) & 0xFF;
                sum[3] += pixel & 0xFF;
            }
        }
        int count = (x1 - x0) * (y1 - y0);
        int half = count / 2;
        return ((sum[0] + half) / count << 24) | ((sum[1] + half) / count << 16) | ((sum[2] + half) / count << 8)
            | (sum[3] + half) / count;
    }

    /**
     * Four LabPBR normal texels (RGBA in memory order) as one: the mean direction, renormalised, and the mean
     * ambient occlusion and height. One texel of the four, as the levels were made before, left a distant wall of a
     * fine normal map glittering with whichever edge normals happened to be picked, and the coarser levels the
     * tracer reads away from the camera aliased worse the finer the pack.
     */
    static int averageNormal(int[] four) {
        // NORMAL_DEFAULT (red and green 0) marks a texture without a normal map: kept as it is, not averaged in.
        for (int texel : four) {
            if ((texel & 0xFFFF) == 0) {
                return four[0];
            }
        }
        if (four[0] == four[1] && four[0] == four[2] && four[0] == four[3]) {
            return four[0];
        }
        double nx = 0;
        double ny = 0;
        double nz = 0;
        int ao = 0;
        int height = 0;
        for (int texel : four) {
            double x = (texel & 0xFF) / 127.5 - 1.0;
            double y = (texel >> 8 & 0xFF) / 127.5 - 1.0;
            nx += x;
            ny += y;
            nz += Math.sqrt(Math.max(0.0, 1.0 - x * x - y * y));
            ao += texel >> 16 & 0xFF;
            height += texel >>> 24;
        }
        double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (length > 1e-6) {
            nx /= length;
            ny /= length;
        }
        int red = (int) Math.round(Math.max(0, Math.min(255, (nx + 1.0) * 127.5)));
        int green = (int) Math.round(Math.max(0, Math.min(255, (ny + 1.0) * 127.5)));
        return (height + 2) / 4 << 24 | (ao + 2) / 4 << 16 | green << 8 | red;
    }

    /**
     * Four LabPBR specular texels as one: the mean roughness (smoothness squared out and back), the mean emission
     * (255, none, counting as 0), and the reflectance or metal and the porosity of one texel, since those are codes as
     * much as amounts (230 and up name a metal). The emission was the strongest of the four, so that a glowing speck
     * stayed lit from afar; but each level then glowed over up to four times the area of the one before, and a few
     * specks spread over the whole sprite a few levels down: glow lichen a short way off was a flat, bright white
     * square. The mean keeps a sprite's glow the same at any distance, its specks blending into a dimmer glow.
     */
    static int averageSpecular(int[] four, int picked) {
        if (four[0] == four[1] && four[0] == four[2] && four[0] == four[3]) {
            return picked;
        }
        double roughness = 0;
        double emission = 0;
        for (int texel : four) {
            double rough = 1.0 - (texel & 0xFF) / 255.0;
            roughness += rough * rough;
            int alpha = texel >>> 24;
            emission += alpha == 255 ? 0.0 : alpha / 254.0;
        }
        emission /= 4.0;
        int smoothness = (int) Math.round((1.0 - Math.sqrt(roughness / 4.0)) * 255.0);
        // No emission keeps the picked texel's 0 or 255: an all-zero texel is a texture without a specular map.
        // A faint mean still glows (1 at least): 0 would read as no emission.
        int alpha = emission <= 0.0 ? picked >>> 24 : Math.max(1, (int) Math.round(emission * 254.0));
        return alpha << 24 | (picked & 0x00FFFF00) | Math.max(0, Math.min(255, smoothness));
    }

    /** NativeImage hands out ARGB, the atlas stores RGBA in memory order. */
    static int toRgba(int argb) {
        int alpha = (argb >>> 24) & 0xFF;
        int red = (argb >>> 16) & 0xFF;
        int green = (argb >>> 8) & 0xFF;
        int blue = argb & 0xFF;
        return (alpha << 24) | (blue << 16) | (green << 8) | red;
    }

    /** How upload makes a map's mip levels: one texel of four, as a LabPBR specular map, as a normal map. */
    static final int MIPS_POINT = 0;
    static final int MIPS_SPECULAR = 1;
    static final int MIPS_NORMAL = 2;

    static int upload(int textureId, ByteBuffer level0, int width, int height, int mipLevels, int dropped, int mips) {
        if (textureId < 0) {
            textureId = TextureProxy.generateTextureId();
        }
        TextureProxy.prepareImage(textureId, mipLevels, width, height, VersionCompat.vkFormatRgba8(), dropped);

        ByteBuffer current = level0;
        int levelWidth = width;
        int levelHeight = height;
        for (int level = 0; level < mipLevels; level++) {
            if (level >= dropped) {
                TextureProxy.queueUpload(MemoryUtil.memAddress(current), levelWidth * levelHeight * 4, levelWidth,
                    textureId, 0, 0, 0, 0, levelWidth, levelHeight, level);
            }
            if (level + 1 >= mipLevels) {
                break;
            }

            int nextWidth = Math.max(1, levelWidth / 2);
            int nextHeight = Math.max(1, levelHeight / 2);
            ByteBuffer next = MemoryUtil.memAlloc(nextWidth * nextHeight * 4);
            for (int y = 0; y < nextHeight; y++) {
                for (int x = 0; x < nextWidth; x++) {
                    int sourceX = Math.min(levelWidth - 1, x * 2);
                    int sourceY = Math.min(levelHeight - 1, y * 2);
                    int texel = current.getInt((sourceY * levelWidth + sourceX) * 4);
                    if (mips != MIPS_POINT) {
                        int[] four = new int[4];
                        for (int i = 0; i < 4; i++) {
                            int sx = Math.min(levelWidth - 1, x * 2 + (i & 1));
                            int sy = Math.min(levelHeight - 1, y * 2 + (i >> 1));
                            four[i] = current.getInt((sy * levelWidth + sx) * 4);
                        }
                        texel = mips == MIPS_NORMAL ? averageNormal(four) : averageSpecular(four, texel);
                    }
                    next.putInt((y * nextWidth + x) * 4, texel);
                }
            }
            if (current != level0) {
                MemoryUtil.memFree(current);
            }
            current = next;
            levelWidth = nextWidth;
            levelHeight = nextHeight;
        }
        if (current != level0) {
            MemoryUtil.memFree(current);
        }
        return textureId;
    }
}
