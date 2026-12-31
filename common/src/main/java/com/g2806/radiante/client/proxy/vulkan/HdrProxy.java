package com.g2806.radiante.client.proxy.vulkan;

/** The native HDR display output (core/render/hdr_output.cpp). */
public final class HdrProxy {

    private HdrProxy() {
    }

    /**
     * Records the HDR composition of Minecraft's final image into the swapchain image on Minecraft's present command
     * buffer, in place of its blit. The swapchain image must be in TRANSFER_DST_OPTIMAL. Returns false when it could
     * not, and the caller blits as usual. {@code flipY}: Minecraft's own blit turns the image upside down (its
     * render targets are stored bottom row first), and the composition has to present it the same way.
     * {@code debugView} tints blue everything shown as SDR, leaving what is shown in HDR as it is.
     * {@code generate} has frame generation show the picture, with its frames between, as
     * {@link FrameGenerationProxy#evaluateAndBlit} does in SDR.
     */
    public static native boolean compose(long commandBuffer, long minecraftImage, int minecraftLayout,
        int minecraftFormat, int width, int height, long swapchainImage, int swapchainWidth, int swapchainHeight,
        float paperWhiteNits, float peakNits, boolean flipY, boolean debugView, boolean generate);

    /**
     * Tells the tone mapper whether the window presents in HDR and at what peak/paper-white brightness, so the world
     * pipeline extends highlights above paper white only while HDR output is active.
     */
    public static native void setTarget(boolean active, float paperWhiteNits, float peakNits);

    /** Whether the window takes HDR10 (Rec. 2020 through the PQ curve) in place of scRGB. */
    public static native void setHdr10(boolean hdr10);

    /**
     * Whether a menu darkens or blurs the world in the frame composed next: all of it is then shown as Minecraft drew it.
     */
    public static native void setWorldDimmed(boolean dimmed);

    /**
     * Whether the display with this point of the desktop is in HDR as Windows runs it: 1 yes, 0 no, -1 where that cannot be
     * told. Takes some milliseconds.
     */
    public static native int displayState(int x, int y);

    /**
     * Development: runs the HDR composition on Minecraft's presented image, logs the scRGB luminance statistics and
     * writes a preview PNG to {@code path} so HDR changes can be verified on any display.
     */
    public static native void capturePreview(long commandBuffer, long minecraftImage, int minecraftLayout,
        int minecraftFormat, int width, int height, float paperWhiteNits, float peakNits, boolean flipY,
        boolean debugView, String path);

    /**
     * The HDR calibration screen's pictures for the following compositions, in fractions of the image, top down:
     * mode 1 is the peak pattern in the first rectangle, mode 2 Minecraft's image with its highlights brought back in
     * both, and mode 0 ends it.
     */
    public static native void setCalibration(int mode, float ax, float ay, float aw, float ah, float bx, float by,
        float bw, float bh);
}
