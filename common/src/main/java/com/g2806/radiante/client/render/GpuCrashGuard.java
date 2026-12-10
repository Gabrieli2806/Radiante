package com.g2806.radiante.client.render;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.option.SettingsFile;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Counts the sessions that ended with the GPU lost, and after {@value #SAFE_MODE_AFTER} in a row starts the next one
 * on a simple pipeline (safe mode), so a setting that hangs the driver does not lock the player out of the game.
 *
 * <p>A loss is counted from two places, as either may see it first: Minecraft's {@code GpuDeviceLossException}
 * (a mixin calls {@link #recordLoss()}), and the renderer, which writes its process id to {@value #NATIVE_MARKER}
 * when one of its own submissions returns {@code VK_ERROR_DEVICE_LOST}; the JVM may not live long enough to say so
 * itself. The process id keeps one loss seen by both from counting twice. A session that is only killed (a dev
 * client stopped by a script, the task manager) counts neither way.
 *
 * <p>The count goes back to zero after a session that closes the game normally or traces
 * {@value #CLEAN_FRAMES} world frames without a loss. Safe mode lasts that one session and saves nothing unless the
 * player applies settings (leaveSafeMode): left alone, their pipeline and shader pack settings come back at the next
 * start.
 */
public final class GpuCrashGuard {

    /** Sessions in a row that lost the GPU before the next starts in safe mode. */
    static final int SAFE_MODE_AFTER = 2;
    /** World frames traced without a loss after which the count is cleared (about ten minutes at 60 fps). */
    static final int CLEAN_FRAMES = 36_000;
    static final String FILE = "gpu_crashes.properties";
    /** Written by the renderer (gpu/diagnostics.cpp) with its process id; the name is kept in step there. */
    static final String NATIVE_MARKER = "gpu_lost.pid";

    private static Path folder;
    private static volatile boolean safeMode;
    private static int count;
    private static long lastPid;
    private static boolean lostThisRun;
    private static boolean cleared;
    private static boolean toldPlayer;

    private GpuCrashGuard() {
    }

    /**
     * The count after a start: the stored one, plus one when the renderer marked a loss that Java did not record
     * (its process id is not the one stored with the count).
     */
    static int countAtStart(int stored, long storedPid, long markerPid) {
        int base = Math.max(0, stored);
        return markerPid > 0 && markerPid != storedPid ? base + 1 : base;
    }

    /** Reads the count left by earlier sessions and decides whether this one runs in safe mode. */
    public static synchronized void start(Path radianteFolder) {
        folder = radianteFolder;
        if (folder == null) {
            return;
        }
        Properties stored = read(folder.resolve(FILE));
        int storedCount = parseInt(stored.getProperty("count"));
        long storedPid = parseLong(stored.getProperty("pid"));
        Path marker = folder.resolve(NATIVE_MARKER);
        long markerPid = Files.exists(marker) ? parseLong(readText(marker).trim()) : 0;
        count = countAtStart(storedCount, storedPid, markerPid);
        lastPid = markerPid > 0 ? markerPid : storedPid;
        if (count != storedCount || markerPid > 0) {
            write();
        }
        try {
            Files.deleteIfExists(marker);
        } catch (IOException e) {
            RadianteClient.LOGGER.warn("Radiante: could not remove {}", marker, e);
        }
        safeMode = count >= SAFE_MODE_AFTER;
        if (safeMode) {
            RadianteClient.LOGGER.warn("Radiante: the GPU was lost in the last {} sessions; this one starts in safe"
                + " mode (a fresh install's pipeline and built-in shader pack, no frame generation, nothing saved until settings are"
                + " applied)", count);
        }
    }

    /** Whether this session runs on the safe pipeline. Set at start-up only. */
    public static boolean safeMode() {
        return safeMode;
    }

    /**
     * The player applied settings (the settings screen, a shader pack, a settings code): safe mode ends and what
     * they applied is saved, over the settings it set aside. Without this, a setting that crashed the GPU at once
     * could never be changed: safe mode saved nothing, and the next start crashed again. The count stays, so a
     * choice that still crashes brings safe mode back two sessions later.
     */
    public static void leaveSafeMode() {
        if (!safeMode) {
            return;
        }
        safeMode = false;
        com.g2806.radiante.client.pipeline.PipelineShaderPack.adoptSettingsFile();
        RadianteClient.LOGGER.info("Radiante: settings applied in safe mode; safe mode ends and they are saved");
    }

    /** Minecraft reported the device lost; called from the exception's constructor. */
    public static synchronized void recordLoss() {
        if (lostThisRun || folder == null) {
            return;
        }
        lostThisRun = true;
        long pid = ProcessHandle.current().pid();
        // The renderer may have marked this same loss already; then the start folds the marker in, not this.
        if (lastPid != pid) {
            count++;
            lastPid = pid;
            write();
        }
        RadianteClient.LOGGER.error("Radiante: the GPU device was lost ({} session(s) in a row)", count);
    }

    /** One world frame traced; enough of them in a row clears the count. Safe mode is told on the first ones. */
    static void onWorldFrame(int levelFrames) {
        if (levelFrames == CLEAN_FRAMES) {
            clearIfClean();
        }
        if (safeMode && !toldPlayer && levelFrames >= 20) {
            toldPlayer = true;
            net.minecraft.client.gui.components.toasts.SystemToast.addOrUpdate(
                net.minecraft.client.Minecraft.getInstance().gui.toastManager(),
                net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
                net.minecraft.network.chat.Component.translatable("radiante.safe_mode.title"),
                net.minecraft.network.chat.Component.translatable("radiante.safe_mode.message"));
        }
    }

    /** The game is closing its device normally. */
    static void onCleanClose() {
        clearIfClean();
    }

    private static synchronized void clearIfClean() {
        if (cleared || lostThisRun || folder == null || count == 0) {
            return;
        }
        // The renderer's own mark of a loss in this process, which Java was not told of.
        Path marker = folder.resolve(NATIVE_MARKER);
        if (Files.exists(marker) && parseLong(readText(marker).trim()) == ProcessHandle.current().pid()) {
            return;
        }
        cleared = true;
        count = 0;
        write();
    }

    private static void write() {
        String text = "# Sessions in a row that lost the GPU; at " + SAFE_MODE_AFTER + " the next starts in safe mode.\n"
            + "count=" + count + "\npid=" + lastPid + "\n";
        try {
            SettingsFile.write(folder.resolve(FILE), text);
        } catch (IOException e) {
            RadianteClient.LOGGER.warn("Radiante: could not write {}", FILE, e);
        }
    }

    private static Properties read(Path file) {
        Properties properties = new Properties();
        if (Files.exists(file)) {
            try {
                properties.load(new StringReader(readText(file)));
            } catch (IOException | IllegalArgumentException e) {
                SettingsFile.keepDamaged(file);
            }
        }
        return properties;
    }

    private static String readText(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static int parseInt(String text) {
        try {
            return text == null ? 0 : Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long parseLong(String text) {
        try {
            return text == null ? 0 : Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
