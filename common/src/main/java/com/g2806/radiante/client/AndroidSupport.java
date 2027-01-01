package com.g2806.radiante.client;

import com.g2806.radiante.client.proxy.vulkan.RendererProxy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Minecraft Java on Android, through a launcher: experimental. A phone's GPU traces rays with ray queries only, inside
 * compute shaders, and gets a frame made for it (docs/dev/android.md).
 */
public final class AndroidSupport {

    private static final boolean ANDROID = detect();

    private AndroidSupport() {
    }

    /** Java says "Linux" there. -Dradiante.android=true or false stands in for what the system looks like. */
    private static boolean detect() {
        String forced = System.getProperty("radiante.android");
        if (forced != null) {
            return Boolean.parseBoolean(forced);
        }
        return System.getenv("ANDROID_ROOT") != null || Files.exists(Path.of("/system/build.prop"));
    }

    public static boolean isAndroid() {
        return ANDROID;
    }

    /** What the phone can still give to the game, in MB, as the system tells it; -1 where it does not. */
    public static long freeMemoryMb() {
        try {
            return freeMemoryMb(Files.readAllLines(Path.of("/proc/meminfo")));
        } catch (IOException | RuntimeException e) {
            return -1L;
        }
    }

    static long freeMemoryMb(List<String> meminfo) {
        for (String line : meminfo) {
            if (line.startsWith("MemAvailable:")) {
                return Long.parseLong(line.replaceAll("\\D", "")) >> 10;
            }
        }
        return -1L;
    }

    static boolean hasRenderer(String arch) {
        return arch.equals("aarch64") || arch.equals("arm64");
    }

    /**
     * Where a library can be loaded from. Android only lets an app load code from under /data, and a launcher may keep the
     * game in the storage it shares with other apps (/storage/emulated/0/Android/data/...): there the library is found
     * and refused ("not accessible for the namespace"). It is then copied to the launcher's own folder, once for each
     * version of it.
     */
    static Path loadable(Path library) {
        Path here = library.toAbsolutePath();
        if (mayLoadFrom(real(here))) {
            return here;
        }
        IOException failed = null;
        for (Path folder : ownFolders(System.getProperty("java.home"), System.getProperty("java.io.tmpdir"),
            System.getenv("HOME"), System.getenv("TMPDIR"))) {
            try {
                Path copy = copyOnce(here, folder.resolve("radiante"));
                RadianteClient.LOGGER.info("Android does not load code from {}: the renderer is loaded from {}", here, copy);
                return copy;
            } catch (IOException e) {
                failed = e;
            }
        }
        RadianteClient.LOGGER.warn("There is no folder of the launcher's own to load the renderer from; trying {}", here, failed);
        return here;
    }

    static boolean mayLoadFrom(String path) {
        return path.startsWith("/data/") || path.startsWith("/mnt/expand/");
    }

    /** Its place without links: /sdcard is one, and /data/user/0 is /data/data. */
    private static String real(Path path) {
        try {
            return path.toRealPath().toString();
        } catch (IOException e) {
            return path.toString();
        }
    }

    private static final Pattern APP = Pattern.compile("^((?:/mnt/expand/[^/]+|/data)/(?:data|user/\\d+)/[^/]+)(?:/.*)?$");

    /** The launcher's folders code can be loaded from, by what Java and the system say of where they are. */
    static List<Path> ownFolders(String... known) {
        Set<Path> folders = new LinkedHashSet<>();
        for (String path : known) {
            Matcher app = path == null ? null : APP.matcher(path);
            if (app != null && app.matches()) {
                folders.add(Path.of(app.group(1), "files"));
                folders.add(Path.of(app.group(1), "cache"));
            }
        }
        for (String path : known) {
            if (path != null && mayLoadFrom(path)) {
                folders.add(Path.of(path));
            }
        }
        return List.copyOf(folders);
    }

    /** The copy of a file in a folder, made again only when the file is another; whole, or not there at all. */
    static Path copyOnce(Path file, Path folder) throws IOException {
        Files.createDirectories(folder);
        Path copy = folder.resolve(file.getFileName().toString());
        if (Files.isRegularFile(copy) && Files.mismatch(file, copy) < 0L) {
            return copy;
        }
        Path part = Files.createTempFile(folder, "prismrt", ".part");
        try {
            Files.copy(file, part, StandardCopyOption.REPLACE_EXISTING);
            Files.move(part, copy, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(part);
        }
        return copy;
    }

    /**
     * Whether a device that counts as a phone's is taken all the same. On Android any is: a phone has one GPU, and
     * turned away the game would have none. On a PC only to try what a phone gets (RADIANTE_AS_PHONE).
     */
    public static boolean allowsDevice(long physicalDevice) {
        return ANDROID || System.getenv("RADIANTE_AS_PHONE") != null
            && RendererProxy.tracingSupport(physicalDevice) == 1;
    }
}
