package com.g2806.radiante.client.hdr;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.proxy.vulkan.HdrProxy;
import org.lwjgl.vulkan.VkSurfaceFormatKHR;

/**
 * HDR display output, the Java half: which window format to ask for, and whether the window got it.
 *
 * With the option on, the window's swapchain is created as 16-bit float scRGB (linear, sRGB primaries, 1.0 = 80
 * nits) when the display offers it; Windows then converts it for the monitor, at whatever depth the monitor is
 * driven with (10 or 12 bits). The swapchain is made again when the option, or the display's own state, changes. The frame is composed for it at present time by the native HdrOutput (see HdrPresentMixin).
 */
public final class HdrDisplay {

    /** VK_FORMAT_R16G16B16A16_SFLOAT. */
    public static final int FORMAT_RGBA16F = 97;
    /** VK_COLOR_SPACE_EXTENDED_SRGB_LINEAR_EXT (scRGB). */
    public static final int COLOR_SPACE_SCRGB = 1000104002;

    private static volatile boolean active;

    private HdrDisplay() {
    }

    /** How often the display is asked whether it is in HDR, while HDR Output is on. */
    private static final long WATCH_NS = 2_000_000_000L;
    /** So many frames in a row without a composition, and the window goes back to SDR for this session. */
    private static final int MOST_FAILURES = 240;

    /** What Windows says of the display the window is on: -1 not known, 0 in SDR, 1 in HDR. */
    private static volatile int displayState = -1;
    private static volatile boolean watching;
    private static long lastWatch;
    /** Whether the surface had an HDR format the last time it was asked for one. */
    private static volatile boolean offered = true;
    private static int failures;
    private static volatile boolean failed;

    private static boolean wanted() {
        return Options.hdrOutput && !failed && displayState != 0;
    }

    /**
     * Once a frame, after it is presented: whether the window has to go over to HDR or back. It does with HDR Output, with
     * HDR switched in Windows, and with the window moved to another display. Left in HDR on a display that is not, white was
     * shown far too bright; left in SDR, HDR waited for the next start.
     */
    public static boolean needsReconfigure() {
        if (!RadianteClient.isNativeLoaded()) {
            return false;
        }
        long now = System.nanoTime();
        if (Options.hdrOutput && !watching && (displayState < 0 || now - lastWatch > WATCH_NS)) {
            lastWatch = now;
            watching = true;
            var window = net.minecraft.client.Minecraft.getInstance().getWindow();
            int x = window.getX() + window.getScreenWidth() / 2;
            int y = window.getY() + window.getScreenHeight() / 2;
            // Asking takes some milliseconds: not on the render thread.
            Thread.ofVirtual().name("Radiante HDR display").start(() -> {
                try {
                    int state = devDisplayState >= 0 ? devDisplayState : HdrProxy.displayState(x, y);
                    if (state != displayState) {
                        RadianteClient.LOGGER.info("HDR Output: the display is {}", state == 1 ? "in HDR"
                            : state == 0 ? "not in HDR; turn it on in the Windows display settings" : "of an unknown state");
                        displayState = state;
                        offered = true;
                    }
                } finally {
                    watching = false;
                }
            });
        }
        return wanted() ? !active && offered : active;
    }

    /** Whether this frame was composed for HDR. Shown without that, the picture is washed out and dark. */
    public static void composed(boolean done) {
        failures = done ? 0 : failures + 1;
        if (failures == MOST_FAILURES) {
            failed = true;
            RadianteClient.LOGGER.warn("The HDR picture could not be made; the window goes back to SDR");
        }
    }

    private static boolean worldDimmed;

    /**
     * A menu is drawn over the world with a dark or blurred ground (ScreenBackgroundMixin). The composition tells the world
     * from what lies over it by its colours, and under a menu's dark grey it was right for one pixel and wrong for the next:
     * rings stood round the sun, and patches on snow.
     */
    public static void dimWorld() {
        worldDimmed = true;
    }

    /** Hands that to the composition of this frame; the next one starts without. */
    public static void syncDimmed() {
        HdrProxy.setWorldDimmed(worldDimmed);
        worldDimmed = false;
    }

    /** Whether the window was created as an HDR (scRGB) swapchain. */
    public static boolean isActive() {
        return active;
    }

    /**
     * The window's surface format when HDR is wanted and offered, or null to let Minecraft pick its usual SDR one.
     * Called whenever Minecraft (re)creates the swapchain.
     */
    public static VkSurfaceFormatKHR pick(VkSurfaceFormatKHR.Buffer formats) {
        if (!wanted()) {
            active = false;
            syncTarget();
            return null;
        }
        for (VkSurfaceFormatKHR format : formats) {
            if (format.format() == FORMAT_RGBA16F && format.colorSpace() == COLOR_SPACE_SCRGB) {
                if (!active) {
                    RadianteClient.LOGGER.info("HDR output on: scRGB swapchain");
                }
                active = true;
                offered = true;
                syncTarget();
                return format;
            }
        }
        if (active || !loggedUnavailable) {
            RadianteClient.LOGGER.warn("HDR output is on, but the display offers no scRGB format; staying SDR. "
                + "Is HDR turned on in the Windows display settings?");
            loggedUnavailable = true;
        }
        offered = false;
        active = false;
        syncTarget();
        return null;
    }

    /** Hands the current HDR display state and nits to the native tone mapper, and frame generation its frames. */
    public static void syncTarget() {
        if (RadianteClient.isNativeLoaded()) {
            HdrProxy.setTarget(active || devOverrideActive, Options.hdrPaperWhiteNits, Options.hdrPeakNits);
            if (active != pushedActive) {
                pushedActive = active;
                com.g2806.radiante.client.render.FrameGeneration.pushGeneratedFrames();
            }
        }
    }

    private static boolean pushedActive;

    /** Development override so automated runs can exercise the full HDR pipeline on an SDR desktop. */
    public static volatile boolean devOverrideActive;
    /** Development: what the display is taken to be, as displayState has it; -1 asks Windows. */
    public static volatile int devDisplayState = -1;
    private static volatile String pendingPreviewPath;

    public static void requestPreviewCapture(String path) {
        pendingPreviewPath = path;
    }

    public static String takePendingPreviewPath() {
        String path = pendingPreviewPath;
        if (path != null) {
            pendingPreviewPath = null;
        }
        return path;
    }

    private static boolean loggedUnavailable;
}
