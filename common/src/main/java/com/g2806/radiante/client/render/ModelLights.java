package com.g2806.radiante.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The light the glowing parts of an item's model cast: a vehicle's headlights, a crystal on a hat. What glows is what
 * the model or its texture says: an element's "light_emission", or the emission of a pack's LabPBR map. Bounces alone
 * found faces that small so rarely that they lit nothing. Render thread only, but for the maps, which are read there.
 */
final class ModelLights {

    /** The emission (0 to 254, 0 where there is none) of the sprites a pack's maps make glow, by sprite. */
    private static final Map<TextureAtlasSprite, byte[]> EMISSION = new ConcurrentHashMap<>();
    /** What each quad glows with; the models of a reload are other quads. */
    private static final Map<BakedQuad, QuadGlow> GLOWS = new WeakHashMap<>();
    private static final QuadGlow DARK = new QuadGlow(0.0f, 0.0f, 0.0f, 0.0f);

    /** How much of a quad glows and how strongly (0 to 1), and the colour of what does. */
    private record QuadGlow(float level, float red, float green, float blue) {
    }

    /** The lights of a model's layer drawn with these tints, in the model's own space, and those of its other tints. */
    private record Lights(int[] tints, int size, LightClusters.Light[] lights, @Nullable Lights next) {
    }

    /**
     * By a layer's first quad, with how many it has. 26.2 port: a layer's list is Minecraft's own, filled anew for
     * every item drawn (26.3 has the model's ItemQuads there), so only the quads in it say which model it is.
     */
    private static final Map<BakedQuad, Lights> LIGHTS = new IdentityHashMap<>();
    /** More than any pack has of glowing models and paints: past it something makes models as it goes. */
    private static final int MAX_KEPT = 4096;
    private static int kept;
    private static final LightClusters.Light[] NONE = {};

    private static final Vector3f POINT = new Vector3f();
    private static final Vector3f NORMAL = new Vector3f();

    private ModelLights() {
    }

    static void reload() {
        EMISSION.clear();
        GLOWS.clear();
        LIGHTS.clear();
        kept = 0;
    }

    /** Keeps the emission of a sprite just stitched into its atlas's LabPBR map (RGBA, emission in alpha). */
    static void noteEmission(TextureAtlasSprite sprite, ByteBuffer map, int width, int height) {
        int spriteWidth = sprite.contents().width();
        int spriteHeight = sprite.contents().height();
        int originX = Math.round(sprite.getU0() * width);
        int originY = Math.round(sprite.getV0() * height);
        byte[] emission = null;
        for (int y = 0; y < spriteHeight; y++) {
            for (int x = 0; x < spriteWidth; x++) {
                int tx = originX + x;
                int ty = originY + y;
                if (tx < 0 || ty < 0 || tx >= width || ty >= height) {
                    continue;
                }
                int value = map.get((ty * width + tx) * 4 + 3) & 0xFF;
                if (value == 0 || value == 255) { // 255: LabPBR's "no emission"
                    continue;
                }
                if (emission == null) {
                    emission = new byte[spriteWidth * spriteHeight];
                }
                emission[y * spriteWidth + x] = (byte) value;
            }
        }
        if (emission != null) {
            EMISSION.put(sprite, emission);
        }
    }

    /** Writes the lights a layer of an item's model casts where it is drawn. */
    static void emit(PoseStack.Pose pose, List<BakedQuad> quads, int[] tints, PBRVertexWriter writer) {
        LightClusters.Light[] lights = lightsOf(quads, tints);
        if (lights.length == 0) {
            return;
        }
        float scale = (float) Math.cbrt(Math.abs(pose.pose().determinant3x3()));
        float dimming = LightClusters.dimming(lights, scale);
        for (LightClusters.Light light : lights) {
            float strength = LightClusters.strength(light, scale) * dimming;
            if (!(strength > 0.0f)) {
                continue;
            }
            pose.pose().transformPosition(light.x, light.y, light.z, POINT);
            NORMAL.zero();
            if (!light.round) {
                pose.transformNormal(light.normalX, light.normalY, light.normalZ, NORMAL).normalize();
            }
            float radius = LightClusters.radius(light, scale);
            float out = LightClusters.distance(light, radius);
            writer.pointLight(POINT.x + NORMAL.x * out, POINT.y + NORMAL.y * out, POINT.z + NORMAL.z * out,
                Math.round(light.red * 255.0f), Math.round(light.green * 255.0f), Math.round(light.blue * 255.0f),
                BedrockPointLights.CAST_STRENGTH * strength, radius);
            if (light.beam) {
                writer.aimPointLight(NORMAL.x, NORMAL.y, NORMAL.z);
            }
        }
    }

    private static LightClusters.Light[] lightsOf(List<BakedQuad> quads, int[] tints) {
        Lights first = LIGHTS.get(quads.get(0));
        for (Lights known = first; known != null; known = known.next) {
            if (known.size == quads.size() && (known.lights.length == 0 || Arrays.equals(known.tints, tints))) {
                return known.lights;
            }
        }
        if (kept >= MAX_KEPT) {
            LIGHTS.clear();
            kept = 0;
            first = null;
        }
        LightClusters clusters = new LightClusters();
        float[] faces = null;
        Vector3f across = new Vector3f();
        Vector3f down = new Vector3f();
        Vector3f middle = new Vector3f();
        for (BakedQuad quad : quads) {
            QuadGlow glow = GLOWS.computeIfAbsent(quad, ModelLights::measure);
            if (glow.level <= 0.0f) {
                continue;
            }
            quad.position(2).sub(quad.position(0), across);
            quad.position(3).sub(quad.position(1), down);
            across.cross(down);
            float twiceArea = across.length();
            if (!(twiceArea > 1.0e-8f)) {
                continue;
            }
            across.div(twiceArea);
            if (across.dot(quad.direction().getUnitVec3f()) < 0.0f) {
                across.negate();
            }
            middle.set(quad.position(0)).add(quad.position(1)).add(quad.position(2)).add(quad.position(3)).mul(0.25f);
            if (faces == null) {
                faces = facesOf(quads);
            }
            if (LightClusters.looksInside(faces, middle.x, middle.y, middle.z, across.x, across.y, across.z)) {
                continue;
            }
            int tintIndex = quad.materialInfo().tintIndex();
            int tint = tintIndex >= 0 && tintIndex < tints.length ? tints[tintIndex] : -1;
            clusters.add(middle.x, middle.y, middle.z, across.x, across.y, across.z, twiceArea * 0.5f, glow.level,
                glow.red * (tint >> 16 & 0xFF) / 255.0f, glow.green * (tint >> 8 & 0xFF) / 255.0f,
                glow.blue * (tint & 0xFF) / 255.0f);
        }
        LightClusters.Light[] lights = clusters.finish();
        LIGHTS.put(quads.get(0), new Lights(tints.clone(), quads.size(), lights.length == 0 ? NONE : lights, first));
        kept++;
        return lights;
    }

    /** The model's faces as LightClusters.looksInside takes them. */
    private static float[] facesOf(List<BakedQuad> quads) {
        float[] faces = new float[quads.size() * 12];
        Vector3f edge = new Vector3f();
        Vector3f other = new Vector3f();
        int at = 0;
        for (BakedQuad quad : quads) {
            put(faces, at, quad.position(0));
            quad.position(1).sub(quad.position(0), edge);
            quad.position(3).sub(quad.position(0), other);
            put(faces, at + 3, edge);
            put(faces, at + 6, other);
            edge.cross(other);
            if (edge.lengthSquared() > 1.0e-12f) {
                edge.normalize();
            }
            if (edge.dot(quad.direction().getUnitVec3f()) < 0.0f) {
                edge.negate();
            }
            put(faces, at + 9, edge);
            at += 12;
        }
        return faces;
    }

    private static void put(float[] faces, int at, org.joml.Vector3fc value) {
        faces[at] = value.x();
        faces[at + 1] = value.y();
        faces[at + 2] = value.z();
    }

    private static QuadGlow measure(BakedQuad quad) {
        TextureAtlasSprite sprite = quad.materialInfo().sprite();
        float declared = Math.clamp(quad.materialInfo().lightEmission() / 15.0f, 0.0f, 1.0f);
        byte[] emission = EMISSION.get(sprite);
        if (declared <= 0.0f && emission == null) {
            return DARK;
        }
        SpriteContents contents = sprite.contents();
        int width = contents.width();
        int height = contents.height();
        float minU = Float.MAX_VALUE;
        float minV = Float.MAX_VALUE;
        float maxU = -Float.MAX_VALUE;
        float maxV = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            long uv = quad.packedUV(i);
            minU = Math.min(minU, UVPair.unpackU(uv));
            maxU = Math.max(maxU, UVPair.unpackU(uv));
            minV = Math.min(minV, UVPair.unpackV(uv));
            maxV = Math.max(maxV, UVPair.unpackV(uv));
        }
        float spanU = sprite.getU1() - sprite.getU0();
        float spanV = sprite.getV1() - sprite.getV0();
        int x0 = Math.clamp((int) Math.floor((minU - sprite.getU0()) / spanU * width + 0.01f), 0, width - 1);
        int y0 = Math.clamp((int) Math.floor((minV - sprite.getV0()) / spanV * height + 0.01f), 0, height - 1);
        int x1 = Math.clamp((int) Math.ceil((maxU - sprite.getU0()) / spanU * width - 0.01f), x0 + 1, width);
        int y1 = Math.clamp((int) Math.ceil((maxV - sprite.getV0()) / spanV * height - 0.01f), y0 + 1, height);

        ByteBuffer[] mips = ((SpriteContentsAccess) contents).radiante$mipImages();
        ByteBuffer pixels = mips.length == 0 ? null : mips[0];
        int rowPixels = pixels == null ? 0 : Math.max(1, ((SpriteContentsAccess) contents).radiante$mipWidth(0));
        float sum = 0.0f;
        float weights = 0.0f;
        float red = 0.0f;
        float green = 0.0f;
        float blue = 0.0f;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                float level = declared;
                if (emission != null) {
                    level = Math.max(level, (emission[y * width + x] & 0xFF) / 254.0f);
                }
                int index = (y * rowPixels + x) * 4;
                boolean known = pixels != null && index + 3 < pixels.capacity();
                level *= known ? (pixels.get(index + 3) & 0xFF) / 255.0f : 1.0f;
                sum += level * level;
                // By its brightness too: the dark rim of a lamp does not dull its colour.
                float r = known ? (pixels.get(index) & 0xFF) / 255.0f : 1.0f;
                float g = known ? (pixels.get(index + 1) & 0xFF) / 255.0f : 1.0f;
                float b = known ? (pixels.get(index + 2) & 0xFF) / 255.0f : 1.0f;
                float weight = level * Math.max(r, Math.max(g, b));
                red += r * weight;
                green += g * weight;
                blue += b * weight;
                weights += weight;
            }
        }
        if (!(weights > 0.0f)) {
            return DARK;
        }
        return new QuadGlow((float) Math.sqrt(sum / ((x1 - x0) * (y1 - y0))), red / weights, green / weights,
            blue / weights);
    }
}
