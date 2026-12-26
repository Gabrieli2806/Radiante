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
