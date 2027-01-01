package com.g2806.radiante.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Where the renderer is loaded from on Android, which refuses code outside the launcher's own folders. */
class AndroidSupportTest {

    @Test
    void sharedStorageIsNoPlaceToLoadFrom() {
        assertFalse(AndroidSupport.mayLoadFrom("/storage/emulated/0/Android/data/a.launcher/files/.minecraft/radiante/libprismrt.so"));
        assertTrue(AndroidSupport.mayLoadFrom("/data/data/a.launcher/files/radiante/libprismrt.so"));
        assertTrue(AndroidSupport.mayLoadFrom("/mnt/expand/1234/user/0/a.launcher/files/libprismrt.so"));
    }

    @Test
    void theLaunchersOwnFolderIsFoundByWhereItsJavaIs() {
        List<Path> folders = AndroidSupport.ownFolders("/data/data/a.launcher/files/games/runtimes/Internal-25", null,
            "/storage/emulated/0/Android/data/a.launcher/files");
        assertEquals(Path.of("/data/data/a.launcher/files"), folders.getFirst());
        assertTrue(folders.stream().noneMatch(folder -> folder.startsWith(Path.of("/storage"))));
        assertEquals(Path.of("/data/user/0/a.launcher/files"),
            AndroidSupport.ownFolders("/data/user/0/a.launcher/cache").getFirst());
        assertTrue(AndroidSupport.ownFolders(null, "/sdcard/games").isEmpty());
    }

    @Test
    void theCopyIsMadeAgainOnlyForAnotherVersion(@TempDir Path folder) throws IOException {
        Path library = Files.writeString(folder.resolve("libprismrt.so"), "one");
        Path own = folder.resolve("own/radiante");
        Path copy = AndroidSupport.copyOnce(library, own);
        var made = Files.getLastModifiedTime(copy);
        assertEquals(made, Files.getLastModifiedTime(AndroidSupport.copyOnce(library, own)));
        Files.writeString(library, "two");
        assertEquals("two", Files.readString(AndroidSupport.copyOnce(library, own)));
        try (Stream<Path> left = Files.list(own)) {
            assertEquals(1, left.count());
        }
    }

    @Test
    void readsWhatMemoryIsLeft() {
        assertEquals(4643L, AndroidSupport.freeMemoryMb(java.util.List.of("MemTotal:       11534336 kB", "MemAvailable:    4754432 kB")));
        assertEquals(-1L, AndroidSupport.freeMemoryMb(java.util.List.of("MemTotal:       11534336 kB")));
    }
}
