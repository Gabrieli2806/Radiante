package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GlowTest {

    @Test
    void fullBrightWritingIsLitByTheDayAndGlowsOnlyInTheDark() {
        assertEquals(0.0f, Glow.ofText(15, 0, 15), "in the sun");
        assertEquals(0.0f, Glow.ofText(15, 14, 0), "by a torch");
        assertEquals(Glow.ofLevel(3), Glow.ofText(15, 0, 4), "at night");
        assertEquals(Glow.ofLevel(3), Glow.ofText(15, 0, -11), "in a cave at night");
    }

    @Test
    void theGlowComesInOneLevelAtATime() {
        assertEquals(0.0f, Glow.ofText(15, 0, 11));
        assertEquals(Glow.ofLevel(1), Glow.ofText(15, 0, 10));
        assertEquals(Glow.ofLevel(2), Glow.ofText(15, 0, 9));
        assertEquals(Glow.ofLevel(3), Glow.ofText(15, 0, 8));
    }

    @Test
    void aModelGlowsAsItAsksAndNoMoreThanEyes() {
        assertEquals(0.0f, Glow.ofModel(0));
        assertEquals(Glow.MOB_EYES, Glow.ofModel(15));
    }
}
