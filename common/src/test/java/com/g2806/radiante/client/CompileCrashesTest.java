package com.g2806.radiante.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompileCrashesTest {

    @TempDir
    Path folder;

    private CompileCrashes start(String key) {
        return new CompileCrashes(this.folder, key);
    }

    private void endsOver(String shader) throws IOException {
        Files.writeString(this.folder.resolve("compiling.txt"), shader + "\n");
    }

    @Test
    void staysOffAfterTwoInARow() throws IOException {
        assertFalse(start("a").leaveOff());
        endsOver("surface.comp (96 KB)");
        assertFalse(start("a").leaveOff());
        endsOver("surface.comp (96 KB)");
        CompileCrashes third = start("a");
        assertTrue(third.leaveOff());
        assertEquals("surface.comp (96 KB)", third.shader());
        assertTrue(start("a").leaveOff());
    }

    @Test
    void aStartThatGoesWellBetweenThemCounts() throws IOException {
        endsOver("surface.comp");
        assertFalse(start("a").leaveOff());
        assertFalse(start("a").leaveOff());
        endsOver("surface.comp");
        assertFalse(start("a").leaveOff());
    }

    @Test
    void anotherDriverOrBuildTriesAgain() throws IOException {
        endsOver("surface.comp");
        start("a").leaveOff();
        endsOver("surface.comp");
        assertTrue(start("a").leaveOff());
        assertFalse(start("b").leaveOff());
    }

    @Test
    void thePlayerCanAskForIt() throws IOException {
        endsOver("surface.comp");
        start("a").leaveOff();
        endsOver("surface.comp");
        CompileCrashes off = start("a");
        assertTrue(off.leaveOff());
        off.forget();
        assertFalse(start("a").leaveOff());
    }
}
