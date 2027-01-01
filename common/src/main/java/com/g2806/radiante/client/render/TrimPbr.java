package com.g2806.radiante.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.lwjgl.system.MemoryUtil;

/**
 * What the trims on armour are made of. The game paints a trim's pattern in its material's palette while it runs, and
 * puts it on a sheet it shares with others in the order they turn up, so no file of a pack is next to it: EntityPbr
 * found nothing, and a gold trim on shining armour was matte paint (#100).
 *
 * <p>Told where each lands (PalettedTextureManagerMixin), a sheet gets LabPBR maps of its own size. A pack's
 * {@code textures/trims/entity/humanoid/silence_s.png} and {@code _n.png} are used where there are any; else the trim
 * is what its palette says, gold as metal and emerald as a polished gem. That only with a pack that has maps for
 * armour: without one nothing worn shines, and the trim alone would.
 */
public final class TrimPbr {

    private static final int METAL = 255; // LabPBR: a metal in the texture's own colour

    /** How smooth each material is and how it reflects: LabPBR's red and green, 0 to 255. */
    private static final Map<String, int[]> MATERIALS = Map.ofEntries(Map.entry("iron", new int[] {190, METAL}),
        Map.entry("gold", new int[] {200, METAL}), Map.entry("copper", new int[] {180, METAL}),
        Map.entry("netherite", new int[] {150, METAL}), Map.entry("diamond", new int[] {225, 43}),
        Map.entry("emerald", new int[] {220, 13}), Map.entry("amethyst", new int[] {215, 12}),
        Map.entry("quartz", new int[] {200, 12}), Map.entry("resin", new int[] {195, 11}),
        Map.entry("lapis", new int[] {150, 10}), Map.entry("redstone", new int[] {120, 10}));

    private record Placed(Identifier pattern, String material, int x, int y, int width, int height) {
    }

    private static final class Sheet {
        final int width;
        final int height;
        final List<Placed> trims = new ArrayList<>();
        boolean changed = true;

        Sheet(int width, int height) {
            this.width = width;
            this.height = height;
        }
    }

    private static final Map<Identifier, Sheet> SHEETS = new HashMap<>();
    /** Whether the packs in use have maps for armour; null until asked after a reload. */
    private static Boolean armourHasMaps;

    private TrimPbr() {
    }

    /** A trim was painted onto a sheet of these many texels, at x and y. */
    public static synchronized void placed(Identifier pattern, Identifier palette, Identifier sheet, int sheetWidth,
        int sheetHeight, int x, int y, int width, int height) {
        String path = palette.getPath();
        String material = path.contains("trim/")
            ? path.substring(path.lastIndexOf('/') + 1).replace("_darker", "") : "";
        Sheet on = SHEETS.computeIfAbsent(sheet, id -> new Sheet(sheetWidth, sheetHeight));
        on.trims.add(new Placed(pattern, material, x, y, width, height));
        on.changed = true;
    }

    /** The sheets are thrown away: at a resource reload, and as the game ends. */
    public static synchronized void clear() {
        SHEETS.clear();
    }

    /** The packs in use changed: whatever is on the sheets by now is looked up again. */
    static synchronized void reload() {
        armourHasMaps = null;
        SHEETS.values().forEach(sheet -> sheet.changed = true);
    }

    /** Render thread, once a frame: the maps of the sheets something was added to. */
    static synchronized void update(ResourceManager resources) {
        for (Map.Entry<Identifier, Sheet> entry : SHEETS.entrySet()) {
            Sheet sheet = entry.getValue();
            if (!sheet.changed) {
                continue;
            }
            int albedoId = TextureTracker.idOf(entry.getKey());
            if (albedoId <= 0) {
                continue; // not mirrored yet: the next frame
            }
            sheet.changed = false;
            build(resources, entry.getKey(), sheet, albedoId);
        }
    }

    private static void build(ResourceManager resources, Identifier location, Sheet sheet, int albedoId) {
        if (armourHasMaps == null) {
            armourHasMaps = !resources.listResources("textures/entity/equipment",
                id -> id.getPath().endsWith("_s.png")).isEmpty();
        }
        ByteBuffer specular = PbrAtlases.fill(sheet.width, sheet.height, 0);
        ByteBuffer normal = PbrAtlases.fill(sheet.width, sheet.height, PbrAtlases.NORMAL_DEFAULT);
        try {
            boolean anySpecular = false;
            boolean anyNormal = false;
            for (Placed trim : sheet.trims) {
                if (copy(resources, trim, "_s", specular, sheet.width)) {
                    anySpecular = true;
                } else if (armourHasMaps && MATERIALS.containsKey(trim.material())) {
                    int[] shine = MATERIALS.get(trim.material());
                    int texel = shine[0] | (shine[1] << 8);
                    for (int y = trim.y(); y < trim.y() + trim.height(); y++) {
                        for (int x = trim.x(); x < trim.x() + trim.width(); x++) {
                            specular.putInt((y * sheet.width + x) * 4, texel);
                        }
                    }
                    anySpecular = true;
                }
                anyNormal |= copy(resources, trim, "_n", normal, sheet.width);
            }
            EntityPbr.setSheet(location, albedoId, sheet.width, sheet.height, anySpecular ? specular : null,
                anyNormal ? normal : null);
        } finally {
            MemoryUtil.memFree(specular);
            MemoryUtil.memFree(normal);
        }
    }

    /** A pack's map for a trim's pattern onto its place on the sheet; false when there is none. */
    private static boolean copy(ResourceManager resources, Placed trim, String suffix, ByteBuffer target, int sheetWidth) {
        Identifier map = Identifier.fromNamespaceAndPath(trim.pattern().getNamespace(),
            "textures/" + trim.pattern().getPath() + suffix + ".png");
        Optional<Resource> resource = resources.getResource(map);
        if (resource.isEmpty()) {
            return false;
        }
        try (InputStream stream = resource.get().open(); NativeImage image = NativeImage.read(stream)) {
            for (int y = 0; y < trim.height(); y++) {
                for (int x = 0; x < trim.width(); x++) {
                    int texel = image.getPixel(x * image.getWidth() / trim.width(),
                        y * image.getHeight() / trim.height());
                    target.putInt(((trim.y() + y) * sheetWidth + trim.x() + x) * 4, PbrAtlases.toRgba(texel));
                }
            }
            return true;
        } catch (IOException e) {
            RadianteRenderer.LOGGER.warn("Could not read PBR map {}", map, e);
            return false;
        }
    }
}
