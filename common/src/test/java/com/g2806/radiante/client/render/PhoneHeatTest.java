package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.g2806.radiante.client.render.PhoneHeat.Pace;
import com.g2806.radiante.client.render.PhoneHeat.Step;
import org.junit.jupiter.api.Test;

/** What a phone is asked for as it heats up and cools down. A usual frame takes 9 million cycles on a Galaxy Z Fold 7. */
class PhoneHeatTest {

    private static final double FRAME = 9.0;

    private static Step after(Pace pace, int looks, int mhz) {
        Step step = null;
        for (int i = 0; i < looks; i++) {
            step = pace.next(FRAME, mhz, 1.0);
        }
        return step;
    }

    private static final Step SIXTY = PhoneHeat.STEPS[0];
    private static final Step THIRTY = PhoneHeat.STEPS[1];
    private static final Step SMALLER = PhoneHeat.STEPS[3];
    private static final Step SMALLEST = PhoneHeat.STEPS[4];

    @Test
    void theLessItsGpuIsAllowedTheFewerFrames() {
        Pace pace = new Pace();
        assertEquals(SIXTY, after(pace, 1, 1200));
        assertEquals(THIRTY, after(pace, 1, 525));
        assertEquals(THIRTY, after(pace, 1, 342));
    }

    @Test
    void whatIsAskedFitsInWhatIsAllowed() {
        for (int mhz = 210; mhz <= 1200; mhz += 10) {
            Step step = after(new Pace(), 20, mhz);
            double takes = FRAME * PhoneHeat.cost(Math.min(step.pixels(), 1.0)) * step.fps();
            assertTrue(takes <= PhoneHeat.LAST_SHARE * mhz, step + " at " + mhz);
        }
    }

    @Test
    void thePictureGetsSmallerOnlyWhereThirtyFramesDoNotFitForAWhile() {
        Pace pace = new Pace();
        assertEquals(THIRTY, after(pace, PhoneHeat.LOOKS_BEFORE_SMALLER - 1, 260));
        // One look that finds more starts the count again.
        assertEquals(THIRTY, after(pace, 1, 342));
        assertEquals(THIRTY, after(pace, PhoneHeat.LOOKS_BEFORE_SMALLER - 1, 260));
        assertEquals(SMALLER, after(pace, 1, 260));
        assertEquals(SMALLER, after(pace, PhoneHeat.LOOKS_BEFORE_SMALLER - 1, 222));
        assertEquals(SMALLEST, after(pace, 1, 222));
        // However hot, never less.
        assertEquals(SMALLEST, after(pace, 100, 100));
    }

    @Test
    void thePictureGrowsBackInOneGoAndTheFramesAfterIt() {
        Pace pace = new Pace();
        assertEquals(SMALLEST, after(pace, 20, 222));
        assertEquals(SMALLEST, after(pace, PhoneHeat.LOOKS_BEFORE_MORE - 1, 1200));
        assertEquals(THIRTY, after(pace, 1, 1200));
        assertEquals(SIXTY, after(pace, PhoneHeat.LOOKS_BEFORE_MORE, 1200));
    }

    @Test
    void aWholeUnfoldedScreenIsCountedForWhatItCosts() {
        double unfolded = 2184.0 * 1968.0 / OutputResolution.PHONE_PIXELS;
        assertEquals(SIXTY, new Pace().next(FRAME, 734, 1.0));
        Pace pace = new Pace();
        assertEquals(THIRTY, pace.next(FRAME, 734, unfolded));
        Step step = null;
        for (int i = 0; i < 20; i++) {
            step = pace.next(FRAME, 342, unfolded);
        }
        assertEquals(PhoneHeat.STEPS[2], step);
    }

    @Test
    void moreIsAskedOnlyAfterAWhileAndLaterEachTimeItWasTooMuch() {
        Pace pace = new Pace();
        // Getting hot in one go, through several steps, is not a step back up that failed.
        after(pace, 1, 1200);
        after(pace, 1, 525);
        after(pace, 1, 342);
        assertEquals(PhoneHeat.LOOKS_BEFORE_MORE, looksUntil(pace, 60));
        after(pace, 1, 342);
        assertEquals(2 * PhoneHeat.LOOKS_BEFORE_MORE, looksUntil(pace, 60));
        for (int i = 0; i < 10; i++) {
            after(pace, 1, 342);
            assertTrue(looksUntil(pace, 60) <= PhoneHeat.MOST_LOOKS_BEFORE_MORE);
        }
    }

    private static int looksUntil(Pace pace, int fps) {
        for (int looks = 1; looks < 1000; looks++) {
            if (after(pace, 1, 1200).fps() == fps) {
                return looks;
            }
        }
        throw new AssertionError("never again");
    }

    /** A phone that does not tell its clock and takes {@code ms} at the most for a whole frame. */
    private static Step untold(Pace pace, Step now, int looks, double ms) {
        for (int i = 0; i < looks; i++) {
            double takes = ms * PhoneHeat.cost(Math.min(now.pixels(), 1.0));
            // One that keeps up lowers its clock until a frame takes most of the time there is for it.
            int fps = (int) Math.min(now.fps(), 1000.0 / takes);
            double told = Math.max(takes, 700.0 / now.fps());
            now = pace.nextUntold(told / PhoneHeat.cost(Math.min(now.pixels(), 1.0)), fps, 1.0);
        }
        return now;
    }

    @Test
    void aPhoneThatDoesNotTellItsClockIsJudgedByTheFramesItMakes() {
        assertEquals(THIRTY, untold(new Pace(), THIRTY, 200, 12.0));
        Pace pace = new Pace();
        Step slow = untold(pace, THIRTY, 1, 45.0);
        assertEquals(THIRTY, slow);
        slow = untold(pace, slow, PhoneHeat.LOOKS_BEFORE_SMALLER, 45.0);
        assertEquals(SMALLEST, slow);
        // Once it is faster it gets its frames and its picture back.
        assertEquals(THIRTY, untold(pace, slow, 4 * PhoneHeat.LOOKS_BEFORE_MORE, 12.0));
    }

    @Test
    void readingsBetweenTwoFramesDoNotCount() {
        assertEquals(660, PhoneHeat.busyClock(new int[] {660, 222, 660, 660, 160, 660, 342, 660, 222, 660}, 10));
        assertEquals(525, PhoneHeat.busyClock(new int[] {525, 0, 0}, 1));
        // A phone that does not tell.
        assertEquals(0, PhoneHeat.busyClock(new int[10], 10));
    }

    @Test
    void theTimeOfAFrameIsReadFromTheSummary() {
        assertEquals(25.5, PhoneHeat.frameMs("25.5 ms (prepare 1.2, flux_sun 0.4)"));
        assertEquals(0.0, PhoneHeat.frameMs(""));
        assertEquals(0.0, PhoneHeat.frameMs(null));
    }

    @Test
    void framesHeldBackByOthersSayNothingOfTheirCost() {
        // Ten frames a second of 35 ms, as a game taken for minimized: the GPU rests two thirds of the time.
        assertTrue(PhoneHeat.slowedByOthers(10, 30, 35.0));
        // Ten because each takes a tenth of a second: that is the phone.
        assertFalse(PhoneHeat.slowedByOthers(10, 30, 95.0));
        assertFalse(PhoneHeat.slowedByOthers(29, 30, 14.0));
    }
}
