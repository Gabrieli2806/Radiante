package com.g2806.radiante.mixin.gui;

import com.g2806.radiante.client.hdr.HdrDisplay;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells HDR output of a menu that darkens the whole world behind it; see HdrDisplay.dimWorld. */
@Mixin(Screen.class)
public class ScreenBackgroundMixin {

    /** The dark gradient behind an inventory. */
    @Inject(method = "extractTransparentBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"))
    private void radiante$gradient(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        HdrDisplay.dimWorld();
    }

    /** The dark texture behind the pause menu and the settings, over the blur. */
    @Inject(method = "extractMenuBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"))
    private void radiante$menu(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        HdrDisplay.dimWorld();
    }
}
