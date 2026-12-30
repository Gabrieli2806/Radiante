package com.g2806.radiante.mixin.backend;

import com.g2806.radiante.client.AndroidSupport;
import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.render.FramePace;
import com.g2806.radiante.client.render.PhoneHeat;
import com.g2806.radiante.client.render.RadianteRenderer;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The frame rate while the game's window is in the background: still on screen, but another window has the focus.
 * Minecraft slows down only a minimized window or an idle player, so a path traced world on a second screen, or
 * behind a browser, kept the graphics card at full load, its heat and fans too. Capped at Background Frame Rate
 * (Options.backgroundFrameRate) while ray tracing is on; nothing while the development scripts drive the game.
 * And what a phone holds without getting hotter (PhoneHeat), and a phone's game that was left and come back to.
 */
@Mixin(FramerateLimitTracker.class)
public abstract class BackgroundFramerateMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @ModifyReturnValue(method = "getFramerateLimit", at = @At("RETURN"))
    private int radiante$capInBackground(int asked) {
        int limit = PhoneHeat.hold(asked);
        if (AndroidSupport.isAndroid()) {
            FramePace.limitedTo(limit);
            // There is no second screen to stand on, and what a launcher says of the focus is not to be relied on.
            return limit;
        }
        int cap = Options.backgroundFrameRate;
        if (cap <= 0 || this.minecraft.isWindowActive() || !RadianteRenderer.isRayTracingEnabled()
            || com.g2806.radiante.client.DevAutomation.isScripted()) {
            return limit;
        }
        return Math.min(limit, cap);
    }

    /** The game was put aside, as far as the window knows, and has been touched since. */
    @Unique
    private boolean radiante$inSight;

    @Inject(method = "onInputReceived", at = @At("TAIL"))
    private void radiante$noteTouch(CallbackInfo ci) {
        if (this.minecraft.getWindow().isIconified()) {
            this.radiante$inSight = true;
        }
    }

    /**
     * A phone's launcher may tell the game that it was put aside and never that it is back: it went on at the ten frames a
     * second of a minimized window for as long as it was played. What is touched is in sight.
     */
    @ModifyExpressionValue(method = "getThrottleReason",
        at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;isIconified()Z"))
    private boolean radiante$putAside(boolean iconified) {
        if (!iconified) {
            this.radiante$inSight = false;
        }
        return iconified && !(AndroidSupport.isAndroid() && this.radiante$inSight);
    }
}
