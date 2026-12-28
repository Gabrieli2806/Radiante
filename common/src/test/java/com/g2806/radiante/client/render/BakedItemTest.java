package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** An item whose texture carries its animation, on a texture made here with one corner and one move. */
class BakedItemTest {

    private static final int[] ART = {10, 20};

    /** A 512 pixel texture with nothing in it but what a test writes. */
    private static final class Sheet implements BakedItem.Pixels {
        final int[] pixels = new int[512 * 512];

        @Override
        public int width() {
            return 512;
        }

        @Override
        public int height() {
            return 512;
        }

        @Override
        public int rgb(int x, int y) {
            return this.pixels[y * 512 + x];
        }

        void number(int n, double value, int extra) {
            this.pixels[384 * 512 + n] = (int) Math.round(value) + 32768 << 8 | extra;
        }

        void vector(int n, double x, double y, double z) {
            number(n, x, 0);
            number(n + 1, y, 0);
            number(n + 2, z, 0);
        }
    }

    private static JsonObject example() throws IOException {
        return JsonParser.parseString(Files.readString(Path.of("../docs/dev/baked-items-example.json"))).getAsJsonObject();
    }

    /** One corner at 9 8 8 of the model, on the piece 2, which move 5 carries 4 pixels up in 8 ticks. */
    private static Sheet sheet() {
        Sheet s = new Sheet();
        s.pixels[384 * 512] = 0x565847;
        s.pixels[384 * 512 + 1] = 0x554E01;
        s.vector(2, 0, 0, -8192);
        s.number(5, 8192, 0);
        s.vector(9, 8 * 512, 8 * 512, 8 * 512);
        s.number(12, 4 * 256, 0);
        s.number(13, 4 * 256, 0);
        s.number(14, 0, 0); // no breathing
        for (int pose = 0; pose < 4; pose++) {
            s.vector(16 + 6 * pose, pose == 1 ? 819.2 : 0, 0, -8192);
            s.vector(19 + 6 * pose, 0, 0, 0);
        }
        int head = 64 + 20 * 5;
        s.number(head + 1, 128, 0); // a key a tick
        s.number(head + 2, 9, 0);
        s.pixels[384 * 512 + head + 4 + 2] = 1000 << 8 | 2;
        for (int key = 0; key < 9; key++) {
            s.number(1000 + 6 * key, 0, 64);
            s.number(1001 + 6 * key, key * 0.5 * 512, 0);
            s.number(1002 + 6 * key, 0, 0);
            s.vector(1003 + 6 * key, 0, 0, 0);
        }
        s.number(324, 9 * 512, 2);
        s.number(325, 8 * 512, 0);
        s.number(326, 8 * 512, 0x7E);
        int u = ART[0];
        int v = ART[1];
        s.pixels[(v + 128) * 512 + u] = v * 512 + u << 8 | 0xC5;
        s.pixels[(v + 256) * 512 + u] = u * 3 + v * 5 + 29 & 255;
        return s;
    }

    private static int tint(int tick, int code) {
        int value = 32767 - (tick % 240 * 128 + code);
        return (0xE0 | value >> 10) << 16 | (0xE0 | value >> 5 & 31) << 8 | 0xE0 | value & 31;
    }

    private static Vector3f place(int code, float ticks) throws IOException {
        BakedItem item = BakedItem.parse(example());
        Sheet s = sheet();
        assertTrue(item.matches(s));
        BakedItem.Corner corner = new BakedItem.Corner();
        // Where the game puts it with no sway: the centre, and a sixteenth of a block for the pixel to its side.
        assertTrue(item.place(s, ART[0], ART[1], tint(100, code), new Vector3f(0.0625f, 0.0f, -1.0f), ticks, corner));
        assertEquals(1.0f, corner.normal.length(), 1.0e-4f);
        return corner.position;
    }

    @Test
    void atRestItIsWhereItsPoseSays() throws IOException {
        Vector3f at = place(0, 130.0f);
        assertEquals(0.0625f, at.x, 0.004f);
        assertEquals(0.0f, at.y, 0.004f);
        assertEquals(-1.0f, at.z, 0.004f);
    }

    @Test
    void aMoveCarriesItsPiece() throws IOException {
        assertEquals(0.0f, place(16, 100.0f).y, 0.004f);
        assertEquals(0.125f, place(16, 104.0f).y, 0.004f);
        assertEquals(0.25f, place(16, 108.0f).y, 0.004f);
    }

    @Test
    void aPoseIsGoneOverToInItsTime() throws IOException {
        // Code 4: from the hip to the sights, a tenth of a block to the side, in four ticks.
        assertEquals(0.0625f, place(4, 100.0f).x, 0.004f);
        assertEquals(0.1625f, place(4, 104.0f).x, 0.004f);
    }

    @Test
    void anotherTextureIsLeftAlone() throws IOException {
        BakedItem item = BakedItem.parse(example());
        assertFalse(item.matches(new Sheet()));
        BakedItem.Corner corner = new BakedItem.Corner();
        Vector3f seen = new Vector3f();
        assertFalse(item.place(sheet(), ART[0] + 1, ART[1], -1, seen, 0.0f, corner));
        assertFalse(item.place(sheet(), 0, 300, -1, seen, 0.0f, corner));
        Sheet wrong = sheet();
        wrong.pixels[(ART[1] + 256) * 512 + ART[0]] ^= 1;
        assertFalse(item.place(wrong, ART[0], ART[1], -1, seen, 0.0f, corner));
    }

    @Test
    void aWrongDefinitionIsRefused() throws IOException {
        JsonObject format = example();
        format.addProperty("format", 2);
        assertThrows(IllegalArgumentException.class, () -> BakedItem.parse(format));
        JsonObject cycle = example();
        cycle.addProperty("cycle", 7);
        assertThrows(IllegalArgumentException.class, () -> BakedItem.parse(cycle));
    }
}
