package com.g2806.radiante.mixin.world;

import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** What the player's tick tells the server at its end, for the ticks Photo Mode leaves out (VersionCompat). */
@Mixin(LocalPlayer.class)
public interface LocalPlayerInvoker {

    @Invoker("sendPosition")
    void radiante$sendPosition();
}
