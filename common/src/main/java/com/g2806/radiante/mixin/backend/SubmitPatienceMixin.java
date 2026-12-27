package com.g2806.radiante.mixin.backend;

import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * How long Minecraft waits for the GPU to finish a frame before it gives up and closes the game. Its five seconds are less
 * than another program can keep the GPU for: with a render going on in Blender beside it, the game closed although nothing
 * was wrong with it. A GPU that has really failed does not need the wait to be noticed: the driver says so by itself, and
 * the wait ends at once with a lost device.
 */
@Mixin(VulkanCommandEncoder.class)
public class SubmitPatienceMixin {

    private static final long PATIENCE_NANOS = 30_000_000_000L;

    @ModifyConstant(method = "submit", constant = @Constant(longValue = 5_000_000_000L))
    private long radiante$waitLonger(long nanos) {
        return PATIENCE_NANOS;
    }
}
