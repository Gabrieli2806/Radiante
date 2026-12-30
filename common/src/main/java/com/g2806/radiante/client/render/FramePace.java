package com.g2806.radiante.client.render;

import com.g2806.radiante.client.proxy.vulkan.RendererProxy;

/**
 * When each frame of a phone is to be shown. Held at 30 on a screen that shows 60, a frame is done at any moment between two
 * refreshes, a few milliseconds sooner or later than the last, and went up at the next refresh whichever that was: of ten,
 * three stood for one or for three of them instead of two, and a turn looked uneven at a steady 30. Android is told the moment
 * instead (VK_GOOGLE_display_timing), a whole frame after the one before, with room for a frame that takes longer.
 */
public final class FramePace {

    /** Above this many frames a second there are not two refreshes for each, and nothing to put in order. */
    private static final int MOST = 45;
    /** The longest refresh a phone's screen has. */
    static final long REFRESH = 1_000_000_000L / 60;
    /** To compare with and without. */
    private static final boolean OFF = System.getenv("RADIANTE_NO_FRAME_PACE") != null;

    private static int limit;
    /** What a frame takes of the GPU; until it is known, as much as a phone usually needs. */
    private static long gpuTime = 20_000_000L;
    private static long shown;

    private FramePace() {
    }

    /** The limit Minecraft holds its frames to. */
    public static void limitedTo(int framesPerSecond) {
        limit = framesPerSecond;
    }

    static void frameTakes(double milliseconds) {
        if (milliseconds > 0.0) {
            gpuTime = (long) (milliseconds * 1.0e6);
        }
    }

    /** Called with the address of the VkPresentInfoKHR a frame is about to be presented with. */
    public static void beforePresent(long presentInfo) {
        if (OFF || limit <= 0 || limit > MOST || !RadianteRenderer.isPhone()) {
            return;
        }
        shown = next(shown, System.nanoTime(), 1_000_000_000L / limit, gpuTime);
        RendererProxy.showAt(presentInfo, shown);
    }

    /**
     * When the frame presented {@code now} is to be shown, the one before having been put at {@code before}: a frame after it,
     * unless this one cannot be done by then, or would wait for longer than it needs to.
     */
    static long next(long before, long now, long frame, long gpuTime) {
        long due = before + frame;
        long done = now + gpuTime;
        return due < done || due > done + REFRESH + frame / 2 ? done + REFRESH : due;
    }
}
