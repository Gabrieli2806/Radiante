package com.g2806.radiante.mixin.world;

import com.g2806.radiante.client.render.ModBackdrop;
import com.g2806.radiante.client.render.RadianteRenderer;
import com.g2806.radiante.client.render.SkyCapture;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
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

    // 26.2 port: no SkyRenderer.render; the sky pass calls renderSunMoonAndStars with the star brightness.
    @Inject(method = "renderSunMoonAndStars", at = @At("HEAD"))
    private void radiante$beforeSky(com.mojang.blaze3d.vertex.PoseStack poseStack, float sunAngle, float moonAngle,
        float starAngle, net.minecraft.world.level.MoonPhase moonPhase, float rainBrightness, float starBrightness,
        CallbackInfo ci) {
        // Stars are due when Minecraft would draw them; a mod that draws its own keeps renderStars from running.
        this.radiante$starsDue = starBrightness > 0.0f && RadianteRenderer.isSkyOverTrace();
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
    @WrapOperation(method = {"renderSkyDisc", "renderDarkDisc", "renderSun", "renderMoon", "renderStars",
        "renderSunriseAndSunset", "renderEndSky", "renderEndFlash"}, at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/systems/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/blaze3d/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/blaze3d/systems/RenderPass;"))
    private RenderPass radiante$passForPicture(CommandEncoder encoder, Supplier<String> label, GpuTextureView color,
        Optional<Vector4fc> clearColor, GpuTextureView depth, OptionalDouble clearDepth, Operation<RenderPass> original) {
        return SkyCapture.isDrawing() ? SkyCapture.pass(encoder, label)
            : original.call(encoder, label, color, clearColor, depth, clearDepth);
    }

    /** The same picture, with the shaders it is taken of. */
    @WrapOperation(method = {"renderSkyDisc", "renderDarkDisc", "renderSun", "renderMoon", "renderStars",
        "renderSunriseAndSunset", "renderEndSky", "renderEndFlash"}, at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/systems/RenderPass;setPipeline(Lcom/mojang/blaze3d/pipeline/RenderPipeline;)V"))
    private void radiante$pipelineForPicture(RenderPass pass, RenderPipeline pipeline, Operation<Void> original) {
        original.call(pass, SkyCapture.isDrawing() ? SkyCapture.pipeline(pipeline) : pipeline);
    }
}
