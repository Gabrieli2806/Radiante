package com.g2806.radiante.mixin.compat;

import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sodium overwrites the methods that mark sections as changed and tells only its own renderer, so a block placed or
 * broken did not show with ray tracing on until all chunks were loaded again (#93). Vanilla's tracker, which
 * {@code ChunkManager} reads, is told here as well. Applied after Sodium's own mixin (a higher priority), or its
 * overwrite would take these calls away again; without Sodium it does nothing.
 */
@Mixin(value = LevelExtractor.class, priority = 1500)
public class SodiumDirtySectionsMixin {

    @Unique
    private static final boolean radiante$SODIUM = com.g2806.radiante.client.compat.OtherMods.has(
        "net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");

    @Shadow
    private @Nullable SectionUpdateTracker sectionUpdateTracker;

    @Unique
    private void radiante$mark(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, boolean fromPlayer) {
        if (!radiante$SODIUM || this.sectionUpdateTracker == null) {
            return;
        }
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    this.sectionUpdateTracker.setDirty(x, y, z, fromPlayer);
                }
            }
        }
    }

    @Unique
    private void radiante$markBlocks(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, boolean fromPlayer) {
        radiante$mark(SectionPos.blockToSectionCoord(minX - 1), SectionPos.blockToSectionCoord(minY - 1),
            SectionPos.blockToSectionCoord(minZ - 1), SectionPos.blockToSectionCoord(maxX + 1),
            SectionPos.blockToSectionCoord(maxY + 1), SectionPos.blockToSectionCoord(maxZ + 1), fromPlayer);
    }

    @Inject(method = "setBlockDirty(Lnet/minecraft/core/BlockPos;Z)V", at = @At("HEAD"))
    private void radiante$onBlock(BlockPos pos, boolean fromPlayer, CallbackInfo ci) {
        radiante$markBlocks(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ(), fromPlayer);
    }

    @Inject(method = "setBlocksDirty(IIIIII)V", at = @At("HEAD"))
    private void radiante$onBlocks(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, CallbackInfo ci) {
        radiante$markBlocks(minX, minY, minZ, maxX, maxY, maxZ, false);
    }

    @Inject(method = "setSectionDirtyWithNeighbors(III)V", at = @At("HEAD"))
    private void radiante$onNeighbours(int x, int y, int z, CallbackInfo ci) {
        radiante$mark(x - 1, y - 1, z - 1, x + 1, y + 1, z + 1, false);
    }

    @Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"))
    private void radiante$onSection(int x, int y, int z, boolean fromPlayer, CallbackInfo ci) {
        radiante$mark(x, y, z, x, y, z, fromPlayer);
    }
}
