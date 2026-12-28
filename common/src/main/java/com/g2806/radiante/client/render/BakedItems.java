package com.g2806.radiante.client.render;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The {@link BakedItem} definitions of the active resource packs, and the first person items drawn with them. Render
 * thread only.
 */
final class BakedItems {

    private static final String FOLDER = "radiante/baked_items";

    private static List<BakedItem> active = List.of();
    /** Whose animation a sprite carries. Cleared with the packs, which make the sprites anew. */
    private static final Map<SpriteContents, Sheet> SHEETS = new IdentityHashMap<>();
    private static final Sheet PLAIN = new Sheet(null, null);

    private static final BakedItem.Corner CORNER = new BakedItem.Corner();
    private static final Vector3f[] POSITIONS = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f WORLD = new Matrix4f();
    private static float ticks;

    private record Sheet(@Nullable BakedItem item, BakedItem.@Nullable Pixels pixels) {
    }

    private record Image(NativeImage image) implements BakedItem.Pixels {
        @Override
        public int width() {
            return this.image.getWidth();
        }

        @Override
        public int height() {
            return this.image.getHeight();
        }

        @Override
        public int rgb(int x, int y) {
            return this.image.getPixel(x, y) & 0xFFFFFF;
        }
    }

    private BakedItems() {
    }

    /** Reads the definitions again, after the resource packs changed. */
    static void reload(ResourceManager resources) {
        SHEETS.clear();
        List<BakedItem> found = new ArrayList<>();
        Map<Identifier, Resource> files = resources.listResources(FOLDER, id -> id.getPath().endsWith(".json"));
        for (Map.Entry<Identifier, Resource> file : files.entrySet()) {
            try (Reader reader = file.getValue().openAsReader()) {
                found.add(BakedItem.parse(JsonParser.parseReader(reader).getAsJsonObject()));
                RadianteRenderer.LOGGER.info("Items animated by a resource pack's shader: {} from {}", file.getKey(),
                    file.getValue().sourcePackId());
            } catch (IOException | RuntimeException e) {
                RadianteRenderer.LOGGER.warn("{} of {} is left out: {}", file.getKey(),
                    file.getValue().sourcePackId(), e.getMessage());
            }
        }
        active = List.copyOf(found);
    }

    /** What the hands of this frame are seen by. Before they are collected. */
    static void begin(Matrix4f viewRotation, LevelRenderState level) {
        if (active.isEmpty()) {
            return;
        }
        VIEW.set(viewRotation);
        viewRotation.invert(WORLD);
        ticks = (float) (level.gameTime % 24000L) + PlayerFrame.worldPartialTicks();
    }

    /** Whether a texture's corners are found, once per texture and answer: a face left out looks like no animation. */
    private static void report(TextureAtlasSprite sprite, boolean placed) {
        if (com.g2806.radiante.client.option.Options.debugLogging) {
            TextureTracker.reportUse("animated item " + sprite.contents().name() + (placed ? " placed" : " has faces left out"));
        }
    }

    private static Sheet sheetOf(TextureAtlasSprite sprite) {
        SpriteContents contents = sprite.contents();
        Sheet known = SHEETS.get(contents);
        if (known != null) {
            return known;
        }
        NativeImage image = ((SpriteContentsAccess) contents).radiante$fullImage();
        Sheet sheet = PLAIN;
        if (image != null && image.getWidth() == BakedItem.WIDE && image.getHeight() == BakedItem.WIDE) {
            Image pixels = new Image(image);
            for (BakedItem item : active) {
                if (item.matches(pixels)) {
                    sheet = new Sheet(item, pixels);
                    break;
                }
            }
        }
        SHEETS.put(contents, sheet);
        return sheet;
    }

    /** Writes a quad of what the first person hand holds as its pack animates it; false when it is an ordinary one. */
    static boolean write(PoseStack.Pose pose, BakedQuad quad, int tint, int light, int overlay, PBRVertexWriter writer) {
        if (active.isEmpty()) {
            return false;
        }
        TextureAtlasSprite sprite = quad.materialInfo().sprite();
        Sheet sheet = sheetOf(sprite);
        if (sheet.item == null) {
            return false;
        }
        float wide = sprite.getU1() - sprite.getU0();
        float high = sprite.getV1() - sprite.getV0();
        Vector3f normal = new Vector3f();
        boolean glows = false;
        for (int vertex = 0; vertex < 4; vertex++) {
            long uv = quad.packedUV(vertex);
            int u = Math.round((UVPair.unpackU(uv) - sprite.getU0()) / wide * BakedItem.WIDE);
            int v = Math.round((UVPair.unpackV(uv) - sprite.getV0()) / high * BakedItem.WIDE);
            Vector3f seen = VIEW.transformPosition(pose.pose().transformPosition(quad.position(vertex), new Vector3f()));
            if (!sheet.item.place(sheet.pixels, u, v, tint, seen, ticks, CORNER)) {
                report(sprite, false);
                return false;
            }
            WORLD.transformPosition(CORNER.position, POSITIONS[vertex]);
            if (vertex == 0) {
                WORLD.transformDirection(CORNER.normal, normal).normalize();
                glows = CORNER.glows;
            }
        }
        report(sprite, true);
        long cast = writer.emissionTint();
        writer.emissionTint(BlockEmissionControls.color(sprite.contents().name()).packed());
        float plain = writer.albedoEmission();
        if (glows) {
            writer.albedoEmission(Glow.ofModel(15));
        }
        for (int vertex = 0; vertex < 4; vertex++) {
            long uv = quad.packedUV(vertex);
            // The tint is a message to the shader, not a colour.
            writer.addVertex(POSITIONS[vertex].x, POSITIONS[vertex].y, POSITIONS[vertex].z).setColor(-1)
                .setUv(UVPair.unpackU(uv), UVPair.unpackV(uv)).setOverlay(overlay).setLight(light)
                .setNormal(normal.x, normal.y, normal.z);
        }
        writer.albedoEmission(plain);
        writer.emissionTint(cast);
        return true;
    }
}
