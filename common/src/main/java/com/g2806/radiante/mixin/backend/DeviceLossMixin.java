package com.g2806.radiante.mixin.backend;

import com.g2806.radiante.client.render.GpuCrashGuard;
import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft makes this exception where any Vulkan call returns VK_ERROR_DEVICE_LOST. Made, not caught: the game
 * ends with it, and the count of sessions that lost the GPU (GpuCrashGuard) must be written before that.
 */
@Mixin(GpuDeviceLossException.class)
public class DeviceLossMixin {

    @Inject(method = "<init>", at = @At("TAIL"))
    private void radiante$recordLoss(CallbackInfo ci) {
        GpuCrashGuard.recordLoss();
    }
}
