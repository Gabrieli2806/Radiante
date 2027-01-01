package com.g2806.radiante.mixin.texture;

import com.g2806.radiante.client.render.TrimPbr;
import com.g2806.radiante.compat.VersionCompat;
import net.minecraft.client.resources.palette.PalettedTextureManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Notes where on its sheet each armour trim is painted, for what it is made of ({@link TrimPbr}). */
@Mixin(PalettedTextureManager.class)
public abstract class PalettedTextureManagerMixin {

    @Inject(method = "prepareSlot", at = @At("RETURN"))
    private void radiante$noteTrim(Identifier pattern, Identifier palette,
        CallbackInfoReturnable<PalettedTextureManager.Handle> cir) {
        PalettedTextureManager.Handle placed = cir.getReturnValue();
        var texture = VersionCompat.gpuTextureOrNull(placed.textureLocation());
        // A texture too large for a sheet has one of its own, which need not be square.
        int size = texture == null ? 0 : texture.getWidth(0);
        if (texture == null || size != texture.getHeight(0)) {
            return;
        }
        int x = Math.round(placed.getU(0.0f) * size);
        int y = Math.round(placed.getV(0.0f) * size);
        int width = Math.round(placed.getU(1.0f) * size) - x;
        int height = Math.round(placed.getV(1.0f) * size) - y;
        if (x >= 0 && y >= 0 && width > 0 && height > 0 && x + width <= size && y + height <= size) {
            TrimPbr.placed(pattern, palette, placed.textureLocation(), size, size, x, y, width, height);
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void radiante$forgetTrims(CallbackInfo ci) {
        TrimPbr.clear();
    }
}
