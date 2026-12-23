package com.g2806.radiante.client.render;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jspecify.annotations.Nullable;

/**
 * The {@link RaisedParts} of the active resource packs, and the limbs made from a head's model with them. Render
 * thread only.
 */
final class RaisedPartModels {

    private static final String FOLDER = "radiante/raised_parts";
    private static final Direction[] DIRECTIONS = Direction.values();

    private static List<RaisedParts> active = List.of();
    /** By the head's part, then by the net it was given. One limb is one part, so its geometry is shared by all. */
    private static final Map<ModelPart, Map<RaisedParts.Layers, ModelPart>> LIMBS = new IdentityHashMap<>();

    private RaisedPartModels() {
    }

    /** Reads the definitions again, after the resource packs changed. */
    static void reload(ResourceManager resources) {
        LIMBS.clear();
        List<RaisedParts> found = new ArrayList<>();
        Map<Identifier, Resource> files = resources.listResources(FOLDER, id -> id.getPath().endsWith(".json"));
        for (Map.Entry<Identifier, Resource> file : files.entrySet()) {
            try (Reader reader = file.getValue().openAsReader()) {
                RaisedParts parts = RaisedParts.parse(JsonParser.parseReader(reader).getAsJsonObject());
                if (parts.detect != null && !detected(resources, parts.detect)) {
                    continue;
                }
                // A pack's own definition comes before the ones Radiante recognises by the shader.
                found.add(parts.detect == null ? 0 : found.size(), parts);
                RadianteRenderer.LOGGER.info("Player models drawn by a resource pack's shader: {} from {}",
                    file.getKey(), file.getValue().sourcePackId());
            } catch (IOException | RuntimeException e) {
                RadianteRenderer.LOGGER.warn("{} of {} is left out: {}", file.getKey(),
                    file.getValue().sourcePackId(), e.getMessage());
            }
        }
        active = List.copyOf(found);
    }

    private static boolean detected(ResourceManager resources, RaisedParts.Detect detect) throws IOException {
        Optional<Resource> shader = resources.getResource(Identifier.parse(detect.shader()));
        if (shader.isEmpty()) {
            return false;
        }
        try (var stream = shader.get().open()) {
            return detect.matches(new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    /** The piece drawn at this height over its entity, or null for everything else. */
    static RaisedParts.@Nullable Match match(float height) {
        for (int i = 0, n = active.size(); i < n; i++) {
            RaisedParts.Match match = active.get(i).match(height);
            if (match != null) {
                return match;
            }
        }
        return null;
    }

    /**
     * Whether the pack's shader would draw the piece with this texture. A limb needs a skin of the known size; the
     * head is drawn with any.
     */
    static boolean drawn(RaisedParts.Match match, @Nullable Identifier texture) {
        RaisedParts.Part part = match.part();
        if (part.wide() != null && !TextureTracker.hasSize(texture, match.rig().textureWidth,
            match.rig().textureHeight)) {
            return false;
        }
        RaisedParts.Texel texel = part.hideIfTransparent();
        return texel == null || !TextureTracker.isTransparent(texture, texel.x(), texel.y());
    }

    /** The net for this skin: a slim one when the piece has one and the skin says so. Null for the head's own. */
    static RaisedParts.@Nullable Layers layers(RaisedParts.Match match, @Nullable Identifier texture) {
        RaisedParts.Part part = match.part();
        if (part.slim() == null || match.rig().slimTexels.isEmpty()) {
            return part.wide();
        }
        List<RaisedParts.Texel> texels = match.rig().slimTexels;
        if (TextureTracker.isTransparent(texture, texels.get(0).x(), texels.get(0).y())) {
            return part.slim();
        }
        for (int i = 0; i < texels.size(); i++) {
            if (!TextureTracker.isBlack(texture, texels.get(i).x(), texels.get(i).y())) {
                return part.wide();
            }
        }
        return part.slim();
    }

    /** The head's part with the texture coordinates of a limb. */
    static ModelPart limb(ModelPart head, List<ModelPart.Cube> cubes, RaisedParts.Layers layers, int width,
        int height) {
        Map<RaisedParts.Layers, ModelPart> made = LIMBS.get(head);
        if (made == null) {
            made = new IdentityHashMap<>();
            LIMBS.put(head, made);
        }
        ModelPart limb = made.get(layers);
        if (limb == null) {
            List<ModelPart.Cube> remapped = new ArrayList<>(cubes.size());
            for (ModelPart.Cube cube : cubes) {
                remapped.add(remap(cube, layers, width, height));
            }
            limb = new ModelPart(remapped, Map.of());
            made.put(layers, limb);
        }
        return limb;
    }

    static ModelPart.Cube remap(ModelPart.Cube cube, RaisedParts.Layers layers, int width, int height) {
        // The constructor makes as many faces as it is told to; they are all replaced.
        Set<Direction> faces = EnumSet.noneOf(Direction.class);
        for (int i = 0; i < cube.polygons.length; i++) {
            faces.add(DIRECTIONS[i]);
        }
        ModelPart.Cube copy = new ModelPart.Cube(0, 0, cube.minX, cube.minY, cube.minZ, cube.maxX - cube.minX,
            cube.maxY - cube.minY, cube.maxZ - cube.minZ, 0.0f, 0.0f, 0.0f, false, width, height, faces);
        for (int i = 0; i < cube.polygons.length; i++) {
            ModelPart.Polygon polygon = cube.polygons[i];
            ModelPart.Vertex[] corners = polygon.vertices().clone();
            float[] us = new float[corners.length];
            float[] vs = new float[corners.length];
            for (int corner = 0; corner < corners.length; corner++) {
                us[corner] = corners[corner].u();
                vs[corner] = corners[corner].v();
            }
            if (RaisedParts.remap(layers, us, vs, width, height)) {
                for (int corner = 0; corner < corners.length; corner++) {
                    corners[corner] = corners[corner].remap(us[corner], vs[corner]);
                }
            }
            copy.polygons[i] = new ModelPart.Polygon(corners, polygon.normal());
        }
        return copy;
    }
}
