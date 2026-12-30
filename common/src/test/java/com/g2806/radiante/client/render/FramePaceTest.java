package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class FramePaceTest {

    private static final long MS = 1_000_000L;
    private static final long FRAME = 1_000_000_000L / 30;

    @Test
    void framesThatComeUnevenlyAreShownEvenly() {
        var random = new Random(7);
        long shown = 0;
        int uneven = 0;
        for (int i = 1; i <= 300; i++) {
            long now = 1000 * MS + i * FRAME + random.nextLong(8 * MS);
            long next = FramePace.next(shown, now, FRAME, 18 * MS);
            assertTrue(next >= now + 18 * MS, "shown before it is done");
            uneven += i > 1 && next - shown != FRAME ? 1 : 0;
            shown = next;
        }
        assertEquals(0, uneven);
    }

    @Test
    void aLateFrameStartsTheBeatAnew() {
        long late = FramePace.next(1000 * MS, 1100 * MS, FRAME, 18 * MS);
        assertEquals(1118 * MS + FramePace.REFRESH, late);
        assertEquals(late + FRAME, FramePace.next(late, 1100 * MS + FRAME, FRAME, 18 * MS));
    }

    @Test
    void framesDoNotPileUpBehindAMomentFarAhead() {
        assertEquals(1018 * MS + FramePace.REFRESH, FramePace.next(5000 * MS, 1000 * MS, FRAME, 18 * MS));
    }
}
