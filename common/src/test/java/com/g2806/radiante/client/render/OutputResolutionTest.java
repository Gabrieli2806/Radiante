package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OutputResolutionTest {

    @Test
    void aPhoneDrawsAsManyPixelsFoldedAndOpen() {
        assertArrayEquals(new int[] {1890, 810}, OutputResolution.AUTO.outputSize(2520, 1080, 0));
        int[] open = OutputResolution.AUTO.outputSize(2184, 1968, 0);
        assertEquals(1890.0 * 810.0, (double) open[0] * open[1], 5000.0);
        assertEquals(2184.0 / 1968.0, (double) open[0] / open[1], 0.01);
    }

    @Test
    void aSmallScreenKeepsItsOwnSize() {
        assertArrayEquals(new int[] {1600, 720}, OutputResolution.AUTO.outputSize(1600, 720, 0));
    }

    @Test
    void aComputerIsNotOfferedAPhonesSize() {
        assertTrue(!OutputResolution.offeredFor(1920, 1080).contains(OutputResolution.AUTO));
        assertEquals(OutputResolution.NATIVE, OutputResolution.DEFAULT);
    }
}
