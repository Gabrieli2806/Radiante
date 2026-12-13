package com.g2806.radiante.mixin.backend;

import com.g2806.radiante.client.render.RadianteRenderer;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VulkanDevice.class)
public class VulkanDeviceMixin {

    @Inject(method = "<init>", at = @At("TAIL"))
    private void radiante$initRenderer(CallbackInfo ci) {
        RadianteRenderer.onDeviceCreated((VulkanDevice) (Object) this);
    }

    /**
     * A pipeline build still running at shutdown is inside the driver on a worker thread, where it cannot be stopped:
     * the device is then not destroyed under it but left to the end of the process, which is ending.
     */
    @Inject(method = "close", at = @At("HEAD"), cancellable = true)
    private void radiante$closeRenderer(CallbackInfo ci) {
        if (!RadianteRenderer.close()) {
            ci.cancel();
        }
    }

    /**
     * 26.4's experimental DXGI presentation hands the swapchain to D3D12, where HDR output, frame generation and
     * Reflex cannot follow; the window keeps the Vulkan swapchain they hook.
     */
    @ModifyVariable(method = "createSurface", at = @At("HEAD"), argsOnly = true)
    private boolean radiante$keepVulkanSwapchain(boolean dxgi) {
        return false;
    }
}
