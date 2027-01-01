package com.g2806.radiante.client.render;

import com.g2806.radiante.client.compat.vivecraft.VivecraftCompat;
import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.photo.PhotoMode;

/**
 * Automatic Resolution: the world is traced in fewer pixels while the GPU does not manage the frames a second the player asked
 * for, and in all of them again once it does. The renderer moves the size by itself from frame to frame, without building
 * anything (traced_size.hpp); here is only when it may.
 *
 * <p>Not in Photo Mode, where a picture is wanted whole, nor in VR, where each eye is a picture of its own. A phone has its
 * own way, by its heat ({@link PhoneHeat}).
 */
public final class AutomaticResolution {

    private static int toldFps;
    private static int toldLeast;

    private AutomaticResolution() {
    }

    /** Before a frame of the world, on the render thread. */
    static void beforeFrame() {
        int fps = wanted(Options.automaticResolutionFps, PhotoMode.isActive(), VivecraftCompat.isVrActive(),
            RadianteRenderer.isPhone());
        int least = Options.automaticResolutionLeast;
        if (fps != toldFps || least != toldLeast) {
            toldFps = fps;
            toldLeast = least;
            Options.nativeSetTracedSize(fps, least, 0);
        }
    }

    static int wanted(int fps, boolean photo, boolean vr, boolean phone) {
        return photo || vr || phone ? 0 : Math.max(0, fps);
    }

    /** Whether the size may move now, for the F3 screen. */
    public static boolean isOn() {
        return toldFps > 0;
    }
}
