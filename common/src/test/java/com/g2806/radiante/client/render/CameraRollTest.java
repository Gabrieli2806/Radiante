package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

/** The tilted camera: the angle a pack hides in the fog and the matrix a pack's shader makes of it. */
class CameraRollTest {

    private static CameraRoll.Fog fog(String json) {
        return CameraRoll.Fog.parse(JsonParser.parseString(json).getAsJsonObject());
    }

    @Test
    void theFogSaysTheAngleOnlyWhenItIsOne() {
        CameraRoll.Fog fog = fog("{\"format\":1,\"fog\":\"clouds_end\",\"centre\":2,\"limit\":1.7,\"lean\":0.28}");
        CameraRoll.Angle angle = fog.angle(512.0f, 3.0f);
        assertEquals(1.0f, angle.roll(), 1.0e-6f);
        assertEquals(0.28f * Math.sin(1.0), angle.lean(), 1.0e-6);
        assertEquals(CameraRoll.Angle.LEVEL, fog.angle(2.5f, 2.5f)); // powder snow
        assertEquals(CameraRoll.Angle.LEVEL, fog.angle(512.0f, 2048.0f)); // the clouds' own distance
        assertEquals(CameraRoll.Angle.LEVEL, fog.angle(512.0f, Float.NaN));
    }

    @Test
    void aTrackOverTheCeilingGoesFurtherToOneSide() {
        CameraRoll.Fog fog = fog("{\"format\":1,\"fog\":\"clouds_end\",\"centre\":2,\"min\":-1.7,\"max\":3.9}");
        assertEquals(3.8f, fog.angle(512.0f, 5.8f).roll(), 1.0e-6f);
        assertEquals(-1.6f, fog.angle(512.0f, 0.4f).roll(), 1.0e-6f);
        assertEquals(CameraRoll.Angle.LEVEL, fog.angle(512.0f, 0.2f));
        assertEquals(CameraRoll.Angle.LEVEL, fog.angle(512.0f, 6.0f));
    }

    @Test
    void theTurnIsTheOneTheShaderMakes() {
        float a = 0.7f;
        float b = 0.18f;
        float s = (float) Math.sin(a);
        float c = (float) Math.cos(a);
        float sb = (float) Math.sin(b);
        float cb = (float) Math.cos(b);
        Matrix4f roll = new Matrix4f(c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1);
        Matrix4f lean = new Matrix4f(1, 0, 0, 0, 0, cb, -sb, 0, 0, sb, cb, 0, 0, 0, 0, 1);
        assertTrue(roll.mul(lean).equals(CameraRoll.matrix(new CameraRoll.Angle(a, b)), 1.0e-6f));
        assertNull(CameraRoll.matrix(CameraRoll.Angle.LEVEL));
    }

    @Test
    void aWrongDefinitionIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> fog("{\"format\":2}"));
        assertThrows(IllegalArgumentException.class, () -> fog("{\"format\":1,\"fog\":\"water\",\"centre\":2}"));
        assertThrows(IllegalArgumentException.class, () -> fog("{\"format\":1,\"fog\":\"sky_end\",\"centre\":2,\"limit\":9}"));
    }
}
