package com.g2806.radiante.mixin.texture;

import com.g2806.radiante.client.render.TrimPbr;
import com.g2806.radiante.compat.VersionCompat;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Notes where on its sheet each armour trim is, for what it is made of ({@link TrimPbr}). 26.2 port: the trims of every
 * pattern in every material are sprites of one atlas, painted as it loads, where 26.3 paints those worn onto sheets
 * (PalettedTextureManagerMixin there). Looked up once for each kind of trim, as it is first worn.
 */
@Mixin(EquipmentLayerRenderer.class)
public abstract class ArmorTrimSpriteMixin {

    /** Made anew with the resources, and with it the atlas. */
    @Inject(method = "<init>", at = @At("TAIL"))
    private void radiante$forgetTrims(CallbackInfo ci) {
        TrimPbr.clear();
    }

    @Inject(method = "lambda$new$1", at = @At("RETURN"))
    private static void radiante$noteTrim(CallbackInfoReturnable<TextureAtlasSprite> cir) {
        TextureAtlasSprite sprite = cir.getReturnValue();
        var texture = VersionCompat.gpuTextureOrNull(sprite.atlasLocation());
        Identifier name = sprite.contents().name();
        // trims/entity/humanoid/silence_gold, or silence_gold_darker on gold armour.
        String path = name.getPath().endsWith("_darker") ? name.getPath().substring(0, name.getPath().length() - 7)
            : name.getPath();
        int material = path.lastIndexOf('_');
        if (texture == null || material < 0) {
            return;
        }
        TrimPbr.placed(name.withPath(path.substring(0, material)), name.withPath("trim/" + path.substring(material + 1)),
            sprite.atlasLocation(), texture.getWidth(0), texture.getHeight(0), sprite.getX(), sprite.getY(),
            sprite.contents().width(), sprite.contents().height());
    }
}
