package com.g2806.radiante.client.gui;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.pipeline.PipelineShaderPack;
import com.g2806.radiante.client.pipeline.ShaderPackLibrary;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

/**
 * What a shader pack's author asks of the pack in use from the Debug section: whether it loads and compiles, and to
 * build it again after an edit. The answer is a popup; the whole of what is wrong is in the log and on the Shader
 * Packs screen.
 */
final class PackCheck {

    private PackCheck() {
    }

    static void start(Minecraft minecraft) {
        String path = PipelineShaderPack.shaderPackPath();
        if (path == null) {
            say(minecraft, Component.translatable("toast.radiante.pack_check.no_pipeline"), null);
            return;
        }
        ShaderPackLibrary.Entry entry = ShaderPackLibrary.entry(path);
        String name = entry != null && entry.displayName() != null ? entry.displayName()
            : ShaderPackHotReload.packName(path);
        // What its card says wrong never stops a pack, so only its author hears of it, here.
        List<String> card = entry == null ? List.of() : entry.info().warnings();
        for (String warning : card) {
            RadianteClient.LOGGER.warn("[shader packs] {}, its card: {}", name, warning);
        }
        boolean started = ShaderPackHotReload.startCheck(minecraft, path, false, result -> {
            if (!result.ok()) {
                say(minecraft, Component.translatable("toast.radiante.pack_check.failed", name),
                    Component.translatable("toast.radiante.pack_check.errors", result.errors().size()));
            } else {
                say(minecraft, Component.translatable("toast.radiante.pack_check.ok", name), card.isEmpty()
                    ? Component.translatable("toast.radiante.pack_check.shaders", result.shaders())
                    : Component.translatable("toast.radiante.pack_check.card", card.get(0)));
            }
        });
        say(minecraft, started ? Component.translatable("toast.radiante.pack_check.running", name)
            : Component.translatable("toast.radiante.pack_check.busy"), null);
    }

    static void reload(Minecraft minecraft) {
        if (ShaderPackHotReload.canReload()
            && !ShaderPackHotReload.startCheck(minecraft, PipelineShaderPack.shaderPackPath(), true, null)) {
            say(minecraft, Component.translatable("toast.radiante.pack_check.busy"), null);
        }
    }

    private static void say(Minecraft minecraft, Component title, Component message) {
        SystemToast.addOrUpdate(minecraft.gui.toastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, title,
            message);
    }
}
