package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** The limbs resource packs draw out of player heads: which piece is which, and the skin each of its faces gets. */
class RaisedPartsTest {

    private static final Path EXAMPLE = Path.of("../docs/dev/raised-parts-example.json");
    private static final Path BUILT_IN = Path.of("src/main/resources/assets/radiante/radiante/raised_parts");

    private static RaisedParts read(Path file) throws IOException {
        return RaisedParts.parse(JsonParser.parseString(Files.readString(file)).getAsJsonObject());
    }

    /**
     * The corners of a box's faces as Minecraft unfolds one (ModelPart.Cube), in pixels: us then vs for each of the
     * top, the bottom (upside down) and the four sides, from the upper right corner.
     */
    private static float[][] box(int u, int v, int w, int h, int d) {
        return new float[][] {
            face(u + d + w, v, u + d, v + d), face(u + d + w + w, v + d, u + d + w, v),
            face(u + d, v + d, u, v + d + h), face(u + d + w, v + d, u + d, v + d + h),
            face(u + d + w + d, v + d, u + d + w, v + d + h), face(u + d + w + d + w, v + d, u + d + w + d, v + d + h)};
    }

    private static float[] face(float right, float first, float left, float second) {
        return new float[] {right, left, left, right, first, first, second, second};
    }

    /** Every corner of a head's two layers given this net has the coordinate the limb's own box has there. */
    private static void assertBoxes(RaisedParts.Layers layers, float[][] inner, float[][] outer) {
        assertRemapped(layers, box(0, 0, 8, 8, 8), inner);
        assertRemapped(layers, box(32, 0, 8, 8, 8), outer);
    }

    private static void assertRemapped(RaisedParts.Layers layers, float[][] head, float[][] limb) {
        for (int face = 0; face < head.length; face++) {
            float[] us = new float[4];
            float[] vs = new float[4];
            for (int corner = 0; corner < 4; corner++) {
                us[corner] = head[face][corner] / 64;
                vs[corner] = head[face][4 + corner] / 64;
            }
            assertTrue(RaisedParts.remap(layers, us, vs, 64, 64), "face " + face);
            for (int corner = 0; corner < 4; corner++) {
                assertEquals(limb[face][corner], us[corner] * 64, 1.0e-3f, "u of face " + face + " corner " + corner);
                assertEquals(limb[face][4 + corner], vs[corner] * 64, 1.0e-3f,
                    "v of face " + face + " corner " + corner);
            }
        }
    }

    @Test
    void limbsGetTheSkinOfAPlayerModel() throws IOException {
        RaisedParts rig = read(EXAMPLE);
        assertBoxes(rig.match(1024).part().wide(), box(40, 16, 4, 12, 4), box(40, 32, 4, 12, 4));
        assertBoxes(rig.match(2048).part().wide(), box(32, 48, 4, 12, 4), box(48, 48, 4, 12, 4));
        assertBoxes(rig.match(5120).part().wide(), box(0, 16, 4, 12, 4), box(0, 32, 4, 12, 4));
        assertBoxes(rig.match(6144).part().wide(), box(16, 48, 4, 12, 4), box(0, 48, 4, 12, 4));
        assertBoxes(rig.match(7168).part().wide(), box(40, 16, 3, 12, 4), box(40, 32, 3, 12, 4));
        assertBoxes(rig.match(8192).part().wide(), box(32, 48, 3, 12, 4), box(48, 48, 3, 12, 4));
        assertBoxes(rig.match(10240).part().wide(), box(0, 0, 10, 16, 1), box(0, 0, 10, 16, 1));
    }

    @Test
    void stablePlayerDisplayIsKnown() throws IOException {
        RaisedParts rig = read(BUILT_IN.resolve("stable_player_display.json"));
        assertNull(rig.match(0.3f));
        assertNull(rig.match(1024));
        RaisedParts.Match torso = rig.match(-3072.4f);
        assertEquals(3, torso.number());
        assertEquals(-3072.0f, torso.raise());
        assertBoxes(torso.part().wide(), box(16, 16, 8, 12, 4), box(16, 32, 8, 12, 4));
        assertBoxes(rig.match(-1024).part().slim(), box(40, 16, 3, 12, 4), box(40, 32, 3, 12, 4));
        assertBoxes(rig.match(-5120).part().wide(), box(16, 48, 4, 12, 4), box(0, 48, 4, 12, 4));

        RaisedParts split = read(BUILT_IN.resolve("stable_player_display_split.json"));
        assertArrayEquals(new float[] {20, 26}, split.match(-1024).part().wide().inner().sidesY());
        assertArrayEquals(new float[] {26, 32}, split.match(-6144).part().wide().inner().sidesY());
        String shader = "#define SPACING 1024.0 SLIMCHECK0 subuvs #define SPLITMODEL ";
        assertTrue(rig.detect.matches(shader + "0"));
        assertFalse(rig.detect.matches(shader + "1"));
        assertTrue(split.detect.matches(shader + "1"));
    }

    @Test
    void piecesAreToldByTheirHeight() throws IOException {
        RaisedParts rig = read(EXAMPLE);
        assertNull(rig.match(0));
        assertNull(rig.match(511));
        assertNull(rig.match(-1024));
        assertNull(rig.match(21 * 1024));
        assertNotNull(rig.match(9 * 1024 + 1.6f));
        assertNull(rig.match(9 * 1024).part().wide());
        assertFalse(rig.match(10 * 1024).own());
        RaisedParts.Match own = rig.match(13 * 1024 + 0.8f);
        assertTrue(own.own());
        assertEquals(13 * 1024, own.raise());
        assertEquals(rig.match(3 * 1024).part(), own.part());
        assertTrue(rig.ownCopy.hides(0.2f, -1.0f, 0.2f));
        assertFalse(rig.ownCopy.hides(0.2f, -1.0f, 0.5f));
        assertFalse(rig.ownCopy.hides(0.0f, 0.9f, 0.0f));
    }

    @Test
    void aFaceThatIsNotAHeadsKeepsItsCoordinates() throws IOException {
        RaisedParts.Layers arm = read(EXAMPLE).match(1024).part().wide();
        float[] us = {0.3f, 0.1f, 0.1f, 0.3f};
        float[] vs = {0.0f, 0.0f, 0.125f, 0.125f};
        assertFalse(RaisedParts.remap(arm, us, vs, 64, 64));
        assertArrayEquals(new float[] {0.3f, 0.1f, 0.1f, 0.3f}, us);
    }

    @Test
    void aBrokenDefinitionSaysWhy() {
        for (String json : new String[] {"{}", "{\"format\":2,\"spacing\":1024,\"parts\":{}}",
            "{\"format\":1,\"spacing\":0,\"parts\":{}}", "{\"format\":1,\"spacing\":1024}",
            "{\"format\":1,\"spacing\":1024,\"parts\":{\"arm\":{}}}",
            "{\"format\":1,\"spacing\":1024,\"parts\":{\"1\":{\"inner\":{\"box\":[1,2,3,4,5]}}}}",
            "{\"format\":1,\"spacing\":1024,\"parts\":{\"1\":{\"hide_if_transparent\":[64,0]}}}"}) {
            assertThrows(JsonParseException.class,
                () -> RaisedParts.parse(JsonParser.parseString(json).getAsJsonObject()), json);
        }
    }
}
