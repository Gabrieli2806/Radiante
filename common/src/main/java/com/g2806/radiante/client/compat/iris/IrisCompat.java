package com.g2806.radiante.client.compat.iris;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.compat.OtherMods;
import com.g2806.radiante.client.render.RadianteRenderer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

/**
 * Iris with one of its shader packs in use. Since Iris runs its packs on Vulkan (26.4), both mods draw the same
 * level on Minecraft's device: Iris's passes over the traced picture gave a washed-out sky with no terrain at less
 * than half the frame rate. While Iris has a pack in use the tracer waits, so the player sees that pack as it is,
 * and traces again as soon as the pack is turned off; a toast says which. Iris without a pack changes nothing.
 *
 * <p>Iris is asked through its public API ({@code IrisApi.isShaderPackInUse}), found once by name, as Radiante is not
 * built against Iris; a different API leaves this off. It is asked once a second from the client tick, not per
 * frame: the pack is switched from Iris's own menu.
 */
public final class IrisCompat {

    private static final String API_CLASS = "net.irisshaders.iris.api.v0.IrisApi";
    private static final int TICKS_BETWEEN_CHECKS = 20;

    private static boolean looked;
    private static Object api;
    private static MethodHandle shaderPackInUse;
    private static volatile boolean packInUse;
    /** The state the player was last told of; nothing is said of no pack while none was ever on. */
    private static boolean told;
    private static int ticks;

    private IrisCompat() {
    }

    /** True while Iris has a shader pack in use; the tracer waits meanwhile. */
    public static boolean packInUse() {
        return packInUse;
    }

    public static void tick(Minecraft minecraft) {
        if (++ticks < TICKS_BETWEEN_CHECKS) {
            return;
        }
        ticks = 0;
        if (!looked) {
            looked = true;
            find();
        }
        if (shaderPackInUse == null) {
            return;
        }
        boolean now;
        try {
            now = (boolean) shaderPackInUse.invoke(api);
        } catch (Throwable mismatch) {
            RadianteClient.LOGGER.warn("Iris integration off: its API answered with an error", mismatch);
            shaderPackInUse = null;
            packInUse = false;
            return;
        }
        if (now != packInUse) {
            packInUse = now;
            RadianteClient.LOGGER.info(now
                ? "Iris has a shader pack in use: ray tracing waits until it is turned off"
                : "Iris shader pack turned off: ray tracing again");
            // As the toggle key does: the renderer handed the world back rebuilds it before drawing.
            if (RadianteRenderer.isActive() && minecraft.level != null) {
                minecraft.levelExtractor.allChanged();
            }
        }
        // Told in a world, where it shows: a pack already on at start-up is told on the first world's ticks.
        if (told != packInUse && minecraft.level != null && RadianteRenderer.isActive()) {
            told = packInUse;
            SystemToast.addOrUpdate(minecraft.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
                Component.translatable(told ? "radiante.iris_pack.on.title" : "radiante.iris_pack.off.title"),
                Component.translatable(told ? "radiante.iris_pack.on.message" : "radiante.iris_pack.off.message"));
        }
    }

    private static void find() {
        if (!OtherMods.has(API_CLASS)) {
            return;
        }
        try {
            Class<?> apiClass = Class.forName(API_CLASS);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            api = lookup.findStatic(apiClass, "getInstance", MethodType.methodType(apiClass)).invoke();
            shaderPackInUse = lookup.findVirtual(apiClass, "isShaderPackInUse", MethodType.methodType(boolean.class));
            RadianteClient.LOGGER.info("Iris found: ray tracing waits while an Iris shader pack is in use");
        } catch (Throwable mismatch) {
            RadianteClient.LOGGER.warn("Iris integration off: this Iris has no API Radiante knows", mismatch);
            api = null;
            shaderPackInUse = null;
        }
    }
}
