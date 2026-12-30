package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PhoneMemoryTest {

    @Test
    void theLauncherTellsHowShortItIs() {
        assertEquals(2, PhoneMemory.level("2 1200 11400 100000\n", 101_000));
        assertEquals(1, PhoneMemory.level("1 1800 11400 100000", 101_000));
    }

    private static void look(PhoneMemory.Watch watch, int level, int times) {
        for (int i = 0; i < times; i++) {
            watch.look(level, 1200);
        }
    }

    @Test
    void aWorldThatLoadsDoesNotMakeThePictureSmaller() {
        var watch = new PhoneMemory.Watch();
        look(watch, 2, PhoneMemory.Watch.LOOKS_BEFORE_SHORT - 1);
        look(watch, 1, 1);
        look(watch, 2, PhoneMemory.Watch.LOOKS_BEFORE_SHORT - 1);
        assertFalse(watch.isShort());
        look(watch, 2, 1);
        assertTrue(watch.isShort());
    }

    @Test
    void itGrowsBackOnce() {
        var watch = new PhoneMemory.Watch();
        look(watch, 2, PhoneMemory.Watch.LOOKS_BEFORE_SHORT);
        look(watch, 1, 500);
        assertTrue(watch.isShort());
        look(watch, 0, PhoneMemory.Watch.LOOKS_BEFORE_SPARE);
        assertFalse(watch.isShort());
        look(watch, 2, PhoneMemory.Watch.LOOKS_BEFORE_SHORT);
        look(watch, 0, 500);
        assertTrue(watch.isShort());
    }

    @Test
    void whatIsOldOrDamagedSaysNothing() {
        assertEquals(0, PhoneMemory.level("2 1200 11400 100000", 100_000 + PhoneMemory.STALE_MS + 1));
        assertEquals(0, PhoneMemory.level("", 0));
        assertEquals(0, PhoneMemory.level("x 1200 11400 100000", 100_000));
    }

    @Test
    void thePictureGivesUpLittleFirst() {
        var watch = new PhoneMemory.Watch();
        look(watch, 2, PhoneMemory.Watch.LOOKS_BEFORE_SHORT);
        assertEquals(0.7, watch.pixels());
        assertTrue(watch.look(2, PhoneMemory.Watch.NEXT_TO_NOTHING - 1));
        assertEquals(0.45, watch.pixels());
        assertFalse(watch.look(2, 500));
    }
}
