package com.g2806.radiante.client.gui;

import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Shown after a change that only takes effect once the game is started again (HDR output, an upscaler this device
 * was not made for): says which, and offers to close the game now or carry on.
 */
final class RestartRequiredScreen extends DialogScreen {

    private final Screen next;
    private final List<Component> changes;

    RestartRequiredScreen(Screen next, List<Component> changes) {
        super(Component.translatable("options.radiante.restart.title"));
        this.next = next;
        this.changes = changes;
    }

    @Override
    protected void fill() {
        say(Component.translatable("options.radiante.restart.message"));
        for (Component change : this.changes) {
            say(Component.literal("• ").append(change), Theme.ACCENT);
        }
        choice(Component.translatable("options.radiante.restart.quit"), () -> this.minecraft.stop());
        choice(Component.translatable("options.radiante.restart.later"), this::onClose);
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.next);
    }
}
