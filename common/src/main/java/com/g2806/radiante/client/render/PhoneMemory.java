package com.g2806.radiante.client.render;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * How short of memory the phone is, as the launcher tells it: Android ends the game when memory runs out, in the middle of
 * play and without a word to it. Nebula Host writes nebula-memory.txt beside the mods folder, one line with the level (0
 * fine, 1 tight, 2 critical), the megabytes left, all there are and when, every two seconds while it is tight.
 */
final class PhoneMemory {

    static final int CRITICAL = 2;
    /** A line older than this is from another time: the launcher writes one every two seconds while it matters. */
    static final long STALE_MS = 15_000;

    private static final Path TOLD = Path.of("nebula-memory.txt");

    private PhoneMemory() {
    }

    /**
     * Whether the picture gives up memory. A world that loads takes the last of it for a moment, and drawn smaller for that
     * alone it stayed so for the whole game; what lasts does not. Once there has been memory to spare for a minute it grows
     * back, but only the once: short of it again, the room is needed for good.
     */
    static final class Watch {
        static final int LOOKS_BEFORE_SHORT = 3;
        static final int LOOKS_BEFORE_SPARE = 30;
        /** Megabytes left under which the picture gives up all it can; above, only what is hardly seen. */
        static final int NEXT_TO_NOTHING = 1000;
        private boolean isShort;
        private boolean mustGiveAll;
        private boolean grewBack;
        private int looks;

        boolean isShort() {
            return this.isShort;
        }

        /** The most of a phone's usual pixels that memory allows. */
        double pixels() {
            return !this.isShort ? Double.MAX_VALUE : this.mustGiveAll ? 0.45 : 0.7;
        }

        /** A look at the level and the megabytes left, one every two seconds; true when that changes what is allowed. */
        boolean look(int level, int left) {
            if (this.isShort && !this.mustGiveAll && level >= CRITICAL && left < NEXT_TO_NOTHING) {
                this.mustGiveAll = true;
                this.looks = 0;
                return true;
            }
            boolean turns = this.isShort ? level == 0 && !this.grewBack : level >= CRITICAL;
            this.looks = turns ? this.looks + 1 : 0;
            if (this.looks < (this.isShort ? LOOKS_BEFORE_SPARE : LOOKS_BEFORE_SHORT)) {
                return false;
            }
            this.looks = 0;
            this.grewBack |= this.isShort;
            this.mustGiveAll = false;
            this.isShort = !this.isShort;
            return true;
        }
    }

    /** The megabytes left, as last told; plenty where nothing was. */
    static int left() {
        try {
            return Files.exists(TOLD) ? Integer.parseInt(Files.readString(TOLD).trim().split("\\s+")[1]) : Integer.MAX_VALUE;
        } catch (IOException | RuntimeException untold) {
            return Integer.MAX_VALUE;
        }
    }

    static int level() {
        try {
            return Files.exists(TOLD) ? level(Files.readString(TOLD), System.currentTimeMillis()) : 0;
        } catch (IOException | SecurityException untold) {
            return 0;
        }
    }

    static int level(String line, long nowMs) {
        String[] parts = line.trim().split("\\s+");
        try {
            return parts.length >= 4 && Math.abs(nowMs - Long.parseLong(parts[3])) <= STALE_MS
                ? Math.clamp(Integer.parseInt(parts[0]), 0, CRITICAL) : 0;
        } catch (NumberFormatException damaged) {
            return 0;
        }
    }
}
