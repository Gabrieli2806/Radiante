package com.g2806.radiante.mixin.debug;

import com.g2806.radiante.client.gui.RadianteDebugEntries;
import net.minecraft.client.gui.components.debug.DebugEntryFps;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Minecraft's frame rate counts only the frames it renders. With frame generation on, the frames on screen go next to
 * it on the same line, the one the F3 screen shows first, so the two can be read together.
 */
@Mixin(DebugEntryFps.class)
public class DebugEntryFpsMixin {

    @ModifyArg(method = "display", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/gui/components/debug/DebugScreenDisplayer;addPriorityLine(Ljava/lang/String;)V"))
    private String radiante$addFramesOnScreen(String line) {
        return RadianteDebugEntries.withFramesOnScreen(line);
    }
}
