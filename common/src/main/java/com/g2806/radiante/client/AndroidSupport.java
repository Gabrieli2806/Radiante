package com.g2806.radiante.client;

import com.g2806.radiante.client.proxy.vulkan.RendererProxy;
import java.nio.file.Files;
import java.nio.file.Path;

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

    static boolean hasRenderer(String arch) {
        return arch.equals("aarch64") || arch.equals("arm64");
    }

    /**
     * Whether a device without ray tracing pipelines is taken all the same. On Android always: a phone has one GPU, and
     * turned away the game would have none. On a PC only to try the phones' path (RADIANTE_NO_RT_PIPELINE).
     */
    public static boolean allowsDevice(long physicalDevice) {
        return ANDROID || System.getenv("RADIANTE_NO_RT_PIPELINE") != null
            && RendererProxy.tracingSupport(physicalDevice) == 1;
    }
}
