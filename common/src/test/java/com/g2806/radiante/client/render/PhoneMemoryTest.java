package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PhoneMemoryTest {

    @Test
    void theLauncherTellsHowShortItIs() {
        assertEquals(2, PhoneMemory.level("2 1200 11400 100000\n", 101_000));
        assertEquals(1, PhoneMemory.level("1 1800 11400 100000", 101_000));
    }

    @Test
    void whatIsOldOrDamagedSaysNothing() {
        assertEquals(0, PhoneMemory.level("2 1200 11400 100000", 100_000 + PhoneMemory.STALE_MS + 1));
        assertEquals(0, PhoneMemory.level("", 0));
        assertEquals(0, PhoneMemory.level("x 1200 11400 100000", 100_000));
    }
}
