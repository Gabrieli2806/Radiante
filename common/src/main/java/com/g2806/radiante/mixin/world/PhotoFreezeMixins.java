package com.g2806.radiante.mixin.world;

import com.g2806.radiante.client.photo.PhotoFreeze;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketProcessor;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Photo Mode holds the world still, on a server too, where Minecraft never pauses (PhotoFreeze). */
public class PhotoFreezeMixins {

    @Mixin(Minecraft.class)
    public abstract static class GameMixin {

        @Shadow
        private volatile boolean pause;

        @Inject(method = "runTick", at = @At("HEAD"))
        private void radiante$restoreBodies(CallbackInfo ci) {
            PhotoFreeze.restoreBodies();
        }

        @Inject(method = "runTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;renderFrame(Z)V"))
        private void radiante$showBodies(CallbackInfo ci) {
            PhotoFreeze.showBodies();
        }

        // The game pauses when a screen asks it to in a world of its own that is not open to LAN. Both of those are
        // answered as if this were one, so the pause goes the loader's own way (NeoForge and Forge tell mods of it).
        @WrapOperation(method = "runTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;hasSingleplayerServer()Z"))
        private boolean radiante$pauseOnServer(Minecraft minecraft, Operation<Boolean> original) {
            return PhotoFreeze.holdsServer(minecraft) || original.call(minecraft);
        }

        /** Asked of no server at all on somebody else's, which the call before it stands in for. */
        @WrapOperation(method = "runTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/server/IntegratedServer;isPublished()Z"))
        private boolean radiante$pauseOpenToLan(IntegratedServer server, Operation<Boolean> original) {
            return !PhotoFreeze.holdsServer((Minecraft) (Object) this) && original.call(server);
        }

        /** Water, lava and fire move with their textures, which run on in a paused game. */
        @WrapOperation(method = "runTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/resources/model/sprite/AtlasManager;tick()V"))
        private void radiante$holdTextures(AtlasManager atlases, Operation<Void> original) {
            if (!PhotoFreeze.isFrozen()) {
                original.call(atlases);
            }
        }

        @Inject(method = "tick", at = @At("TAIL"))
        private void radiante$afterPausedTick(CallbackInfo ci) {
            if (this.pause) {
                PhotoFreeze.afterPausedTick((Minecraft) (Object) this);
            }
        }
    }

    @Mixin(PacketProcessor.class)
    public static class QueueMixin {

        @Inject(method = "processQueuedPackets", at = @At("HEAD"))
        private void radiante$keptPacketsFirst(CallbackInfo ci) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null && (Object) this == minecraft.packetProcessor()) {
                PhotoFreeze.beforePackets(minecraft);
            }
        }
    }

    @Mixin(targets = "net.minecraft.network.PacketProcessor$ListenerAndPacket")
    public abstract static class PacketMixin implements PhotoFreeze.Held {

        @Shadow
        @Final
        private PacketListener listener;

        @Shadow
        @Final
        private Packet<?> packet;

        @Shadow
        public abstract void handle();

        @Override
        public void radiante$handle() {
            this.handle();
        }

        @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
        private void radiante$keep(CallbackInfo ci) {
            if (PhotoFreeze.takes(this, this.listener, this.packet)) {
                ci.cancel();
            }
        }
    }

    @Mixin(EntityRenderDispatcher.class)
    public static class DispatcherMixin {

        @Inject(method = "extractEntity", at = @At("HEAD"), cancellable = true)
        private void radiante$asInThePhoto(Entity entity, float partialTicks,
            CallbackInfoReturnable<EntityRenderState> cir) {
            EntityRenderState shown = PhotoFreeze.shownState(entity);
            if (shown != null) {
                cir.setReturnValue(shown);
            }
        }
    }
}
