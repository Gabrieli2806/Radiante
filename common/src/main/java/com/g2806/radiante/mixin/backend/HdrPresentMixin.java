package com.g2806.radiante.mixin.backend;

import com.g2806.radiante.client.hdr.HdrDisplay;
import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.proxy.vulkan.FrameGenerationProxy;
import com.g2806.radiante.client.proxy.vulkan.HdrProxy;
import com.g2806.radiante.client.render.FrameGeneration;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.api.CommandEncoderBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanConst;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import java.nio.IntBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRSurface;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkImageBlit;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkSurfaceFormatKHR;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * HDR display output: the window's swapchain format, and the present. Minecraft presents by blitting its main
 * render target into the swapchain image; with an HDR swapchain that blit becomes the native HDR composition
 * (HdrProxy.compose), which writes the same image, brighter where the traced world is. See HdrDisplay.
 */
@Mixin(VulkanGpuSurface.class)
public abstract class HdrPresentMixin {

    @Shadow
    private int swapchainWidth;
    @Shadow
    private int swapchainHeight;

    @Shadow
    @Final
    private VulkanDevice device;
    @Shadow
    @Final
    private long surface;
    @Shadow
    @Final
    @Mutable
    private int swapchainImageFormat;

    @Shadow
    public abstract VkSurfaceFormatKHR pickSwapchainSurfaceFormat(VkSurfaceFormatKHR.Buffer formats);

    /**
     * Minecraft picks the window's format once, with the surface. Picked again here when HDR is to start or stop, so that
     * it does without the game being started again.
     */
    @Inject(method = "configure", at = @At("HEAD"))
    private void radiante$pickAgain(CallbackInfo ci) {
        if (!HdrDisplay.needsReconfigure()) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            VkPhysicalDevice physicalDevice = this.device.vkDevice().getPhysicalDevice();
            IntBuffer count = stack.callocInt(1);
            if (KHRSurface.vkGetPhysicalDeviceSurfaceFormatsKHR(physicalDevice, this.surface, count, null)
                != VK12.VK_SUCCESS || count.get(0) == 0) {
                return;
            }
            VkSurfaceFormatKHR.Buffer formats = VkSurfaceFormatKHR.calloc(count.get(0), stack);
            if (KHRSurface.vkGetPhysicalDeviceSurfaceFormatsKHR(physicalDevice, this.surface, count, formats)
                != VK12.VK_SUCCESS) {
                return;
            }
            this.swapchainImageFormat = pickSwapchainSurfaceFormat(formats).format();
        }
    }

    /** Minecraft names the ordinary colour space whatever the format is; the one HDR was picked with goes with it. */
    @ModifyArg(method = "configure", at = @At(value = "INVOKE",
        target = "Lorg/lwjgl/vulkan/VkSwapchainCreateInfoKHR;imageColorSpace(I)Lorg/lwjgl/vulkan/VkSwapchainCreateInfoKHR;"))
    private int radiante$hdrColorSpace(int colorSpace) {
        return HdrDisplay.isActive() ? HdrDisplay.colorSpace() : colorSpace;
    }

    /** The texture being presented this call, for the redirect below. */
    @Unique
    private GpuTextureView radiante$presented;

    @Inject(method = "pickSwapchainSurfaceFormat", at = @At("HEAD"), cancellable = true)
    private void radiante$pickHdrFormat(VkSurfaceFormatKHR.Buffer formats,
        CallbackInfoReturnable<VkSurfaceFormatKHR> cir) {
        // HDR output is composed by the native renderer; without it the swapchain stays SDR.
        if (!com.g2806.radiante.client.RadianteClient.isNativeLoaded()) {
            return;
        }
        VkSurfaceFormatKHR hdr = HdrDisplay.pick(formats);
        if (hdr != null) {
            cir.setReturnValue(hdr);
        }
    }

    @Inject(method = "blitFromTexture", at = @At("HEAD"))
    private void radiante$notePresented(CommandEncoderBackend encoder, GpuTextureView view, CallbackInfo ci) {
        this.radiante$presented = view;
    }

    @Redirect(method = "blitFromTexture", at = @At(value = "INVOKE",
        target = "Lorg/lwjgl/vulkan/VK12;vkCmdBlitImage(Lorg/lwjgl/vulkan/VkCommandBuffer;JIJILorg/lwjgl/vulkan/VkImageBlit$Buffer;I)V"))
    private void radiante$composeHdr(VkCommandBuffer commandBuffer, long srcImage, int srcLayout, long dstImage,
        int dstLayout, VkImageBlit.Buffer regions, int filter) {
        GpuTextureView view = this.radiante$presented;
        this.radiante$presented = null;
        if (com.g2806.radiante.client.RadianteClient.isNativeLoaded()) {
            HdrDisplay.syncDimmed();
        }
        String previewPath = HdrDisplay.takePendingPreviewPath();
        if (previewPath != null && view != null && view.texture() instanceof VulkanGpuTexture previewTex) {
            boolean flipY = regions.srcOffsets(0).y() > regions.srcOffsets(1).y()
                != regions.dstOffsets(0).y() > regions.dstOffsets(1).y();
            HdrProxy.capturePreview(commandBuffer.address(), srcImage, srcLayout,
                VulkanConst.toVk(previewTex.getFormat()), view.getWidth(0), view.getHeight(0),
                Options.hdrPaperWhiteNits, Options.hdrPeakNits, flipY, Options.hdrDebugView, previewPath);
        }
        if (!HdrDisplay.composes() && FrameGeneration.isActive() && view != null
            && view.texture() instanceof VulkanGpuTexture texture) {
            // Frame generation: the generated frames are evaluated here, and the first of them replaces the blit.
            boolean flipY = regions.srcOffsets(0).y() > regions.srcOffsets(1).y()
                != regions.dstOffsets(0).y() > regions.dstOffsets(1).y();
            if (FrameGenerationProxy.evaluateAndBlit(commandBuffer.address(), srcImage,
                VulkanConst.toVk(texture.getFormat()), view.getWidth(0), view.getHeight(0), dstImage,
                this.swapchainWidth, this.swapchainHeight, flipY)) {
                return;
            }
        }
        if (HdrDisplay.composes() && view != null && view.texture() instanceof VulkanGpuTexture texture) {
            int width = view.getWidth(0);
            int height = view.getHeight(0);
            // Follow Minecraft's blit in everything but the conversion: it flips the image vertically.
            boolean flipY = regions.srcOffsets(0).y() > regions.srcOffsets(1).y()
                != regions.dstOffsets(0).y() > regions.dstOffsets(1).y();
            boolean composed = HdrProxy.compose(commandBuffer.address(), srcImage, srcLayout,
                VulkanConst.toVk(texture.getFormat()), width, height, dstImage, this.swapchainWidth,
                this.swapchainHeight, Options.hdrPaperWhiteNits, Options.hdrPeakNits, flipY, Options.hdrDebugView,
                FrameGeneration.isActive());
            HdrDisplay.composed(composed);
            if (composed) {
                return;
            }
        }
        VK12.vkCmdBlitImage(commandBuffer, srcImage, srcLayout, dstImage, dstLayout, regions, filter);
    }
}
