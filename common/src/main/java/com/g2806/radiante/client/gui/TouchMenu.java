package com.g2806.radiante.client.gui;

import com.g2806.radiante.client.option.Options;

/**
 * What Radiante's screens do for a finger. A finger scrolls by dragging, which works with a mouse as well, so what was
 * pressed acts when it is let go and only where nothing was dragged. The sizes are for Touch-Friendly Menu, which a phone
 * has on: a finger covers more than a pointer, and has no way to rest on something without pressing it.
 */
final class TouchMenu {

    /** How far a press may stray and still count as one, in the menu's pixels. */
    static final int SLOP = 4;
    /** Pressed this long, a row is being read, not changed. */
    static final long HOLD_MS = 500;
    /** What a button takes in above and below what is drawn of it. */
    private static final int REACH = 6;

    private TouchMenu() {
    }

    static boolean on() {
        return Options.touchMenu;
    }

    static int row() {
        return on() ? 26 : Theme.ROW;
    }

    static int reach() {
        return on() ? REACH : 0;
    }

    /** One press on a list, from where it began until it is let go. */
    static final class Press {
        private double x;
        private double y;
        private double scroll;
        private long since;
        private boolean down;
        private boolean dragged;
        int button;
        boolean twice;

        void begin(double x, double y, double scroll, long nowMs) {
            this.x = x;
            this.y = y;
            this.scroll = scroll;
            this.since = nowMs;
            this.down = true;
            this.dragged = false;
        }

        boolean down() {
            return this.down;
        }

        double x() {
            return this.x;
        }

        double y() {
            return this.y;
        }

        /** Whether it went sideways, off the spot and before it scrolled anything: what a slider is moved by. */
        boolean sideways(double toX, double toY) {
            return this.down && !this.dragged && Math.abs(toX - this.x) > SLOP
                && Math.abs(toX - this.x) >= Math.abs(toY - this.y);
        }

        /** Whether it scrolls now; once it has, it goes on however little it moves. */
        boolean scrolls(double toY) {
            this.dragged |= this.down && Math.abs(toY - this.y) > SLOP;
            return this.dragged;
        }

        /** Where the list is to stand, unclamped: what was under the finger stays there. */
        double scrollAt(double toY) {
            return this.scroll - (toY - this.y);
        }

        boolean held(long nowMs) {
            return this.down && !this.dragged && nowMs - this.since >= HOLD_MS;
        }

        /** Lets go; true when it was a press on the spot. */
        boolean end() {
            boolean spot = this.down && !this.dragged;
            this.down = false;
            return spot;
        }

        /** Something else took it over. */
        void drop() {
            this.down = false;
        }
    }

    static long nowMs() {
        return System.nanoTime() / 1_000_000L;
    }
}
