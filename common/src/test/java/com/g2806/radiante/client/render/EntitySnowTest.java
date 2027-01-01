package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EntitySnowTest {

    private static float after(float amount, int seconds, boolean falls, boolean warm, boolean runs) {
        for (int i = 0; i < seconds * 2; i++) {
            amount = EntitySnow.next(amount, 0.5f, falls, warm, runs);
        }
        return amount;
    }

    @Test
    void itSettlesInTheSnowfallAndGoesUnderARoof() {
        assertEquals(0.5f, after(0.0f, 45, true, false, false), 0.02f);
        assertEquals(1.0f, after(0.0f, 300, true, false, false));
        assertEquals(0.5f, after(1.0f, 30, false, false, false), 0.02f);
        assertEquals(0.0f, after(1.0f, 300, false, false, false));
    }

    @Test
    void aFireMeltsItEvenWhileItSnows() {
        assertEquals(0.0f, after(1.0f, 11, true, true, false));
    }

    @Test
    void aRunShakesItOffButNotAllOfIt() {
        float left = after(1.0f, 10, true, false, true);
        assertTrue(left > 0.1f && left < 0.3f, "left: " + left);
        // Little of it stays little, and goes on settling as far as a run lets it.
        assertTrue(after(0.05f, 5, true, false, true) > 0.05f);
    }
}
