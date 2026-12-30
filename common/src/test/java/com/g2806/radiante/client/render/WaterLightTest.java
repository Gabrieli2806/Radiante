package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class WaterLightTest {

    private static int[] sky(int... around) {
        int[] sky = new int[4];
        WaterLight.corners(around, new int[9], sky, new int[4]);
        return sky;
    }

    @Test
    void aCornerHasTheMeanOfTheBlocksThatMeetInIt() {
        assertArrayEquals(new int[] {240, 232, 240, 232}, sky(15, 15, 14, 15, 15, 14, 15, 15, 14));
    }

    @Test
    void blocksSideBySideAgreeOnTheirEdge() {
        int[] left = sky(15, 14, 13, 15, 14, 13, 15, 14, 13);
        int[] right = sky(14, 13, 12, 14, 13, 12, 14, 13, 12);
        assertEquals(left[1], right[0]);
        assertEquals(left[3], right[2]);
    }

    @Test
    void solidBlocksDoNotDarkenTheWaterBesideThem() {
        assertArrayEquals(new int[] {240, 240, 240, 240}, sky(-1, -1, -1, 15, 15, 15, -1, 15, 15));
    }
}
