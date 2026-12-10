package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** How the sessions that lost the GPU are counted at start-up, from the stored count and the renderer's marker. */
class GpuCrashGuardTest {

    @Test
    void noMarkerKeepsTheStoredCount() {
        assertEquals(0, GpuCrashGuard.countAtStart(0, 0, 0));
        assertEquals(1, GpuCrashGuard.countAtStart(1, 4242, 0));
    }

    @Test
    void aLossOnlyTheRendererSawCounts() {
        // Java never ran its mixin (the JVM died first): the marker's process is not the stored one.
        assertEquals(1, GpuCrashGuard.countAtStart(0, 0, 777));
        assertEquals(2, GpuCrashGuard.countAtStart(1, 4242, 777));
    }

    @Test
    void aLossSeenByBothCountsOnce() {
        // Java counted it with its own process id; the renderer marked the same process.
        assertEquals(1, GpuCrashGuard.countAtStart(1, 777, 777));
    }

    @Test
    void aDamagedCountReadsAsZero() {
        assertEquals(1, GpuCrashGuard.countAtStart(-3, 0, 5));
    }

    @Test
    void safeModeComesAfterTwoSessionsInARow() {
        assertEquals(2, GpuCrashGuard.SAFE_MODE_AFTER);
    }
}
