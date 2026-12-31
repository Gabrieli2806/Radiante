package com.g2806.radiante.mixin.world;

import com.g2806.radiante.client.render.ModBackdrop;
import com.g2806.radiante.client.render.RadianteRenderer;
import com.g2806.radiante.client.render.SkyCapture;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Minecraft's sky pass, run over the traced picture with nothing of Minecraft's own in it: the sky, sun, moon and
 * stars are traced. What is left is what other mods add to the sky there (ModBackdrop), which lands on the traced
 * sky.
 */
@Mixin(value = SkyRenderer.class, priority = 2000)
public class SkyRendererMixin {

    @Unique
    private boolean radiante$starsDue;

    @Inject(method = {"renderSkyDisc", "renderDarkDisc", "renderSun", "renderMoon", "renderSunriseAndSunset",
        "renderEndSky", "renderEndFlash"}, at = @At("HEAD"), cancellable = true)
    private void radiante$noSkyOverTrace(CallbackInfo ci) {
        if (RadianteRenderer.isSkyOverTrace()) {
            ci.cancel();
        }
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void radiante$beforeSky(GpuBufferSlice fog, SkyRenderState state, CallbackInfo ci) {
        // Stars are due when Minecraft would draw them; a mod that draws its own keeps renderStars from running.
        this.radiante$starsDue = state.starBrightness > 0.0f && RadianteRenderer.isSkyOverTrace();
    }

    @Inject(method = "renderStars", at = @At("HEAD"), cancellable = true)
    private void radiante$noStarsOverTrace(CallbackInfo ci) {
        if (RadianteRenderer.isSkyOverTrace()) {
            this.radiante$starsDue = false;
            ModBackdrop.setModStars(false);
            ci.cancel();
        }
    }

    @Inject(method = "renderSunMoonAndStars", at = @At("RETURN"))
    private void radiante$afterStars(CallbackInfo ci) {
        if (this.radiante$starsDue) {
            ModBackdrop.setModStars(true);
        }
    }

    /** While Radiante takes a picture of the sky the packs draw, it goes there and not to the screen. */
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
        target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/renderpearl/api/commands/RenderPass;"))
    private RenderPass radiante$passForPicture(CommandEncoder encoder, Supplier<String> label, GpuTextureView color,
        Optional<Vector4fc> clearColor, GpuTextureView depth, OptionalDouble clearDepth, Operation<RenderPass> original) {
        return SkyCapture.isDrawing() ? SkyCapture.pass(encoder, label)
            : original.call(encoder, label, color, clearColor, depth, clearDepth);
    }
}
