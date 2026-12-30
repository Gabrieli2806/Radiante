package com.g2806.radiante.client.render;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.LightLayer;

/**
 * Minecraft's light on top of a block of water, corner by corner. The fluid renderer gives the whole face the light of its
 * block, and the shaders let water glow by how open to the sky that says it is: from all to nothing in two levels of light,
 * so at the bottom of a pit the glow went down in steps, a block each. Here each corner has the mean of the blocks that meet
 * in it, and as the blocks round a corner agree on that, the light runs on from one to the next.
 *
 * <p>One a building thread, filled anew for each block of water.
 */
final class WaterLight {

    /** Light as vertices carry it, 16 a level: block and sky, at the corners (0,0), (1,0), (0,1) and (1,1) of x and z. */
    private final int[] block = new int[4];
    private final int[] sky = new int[4];
    private final int[] blockAround = new int[9];
    private final int[] skyAround = new int[9];
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

    /** Reads the light round a block of water; false where it is the same all over, and the face's own does. */
    boolean read(BlockAndLightGetter level, BlockPos pos) {
        boolean even = true;
        for (int z = -1; z <= 1; z++) {
            for (int x = -1; x <= 1; x++) {
                int i = x + 1 + (z + 1) * 3;
                this.at.setWithOffset(pos, x, 0, z);
                if (i != 4 && level.getBlockState(this.at).isSolidRender()) {
                    // Dark inside, and no water's neighbour in the light.
                    this.skyAround[i] = -1;
                    continue;
                }
                int blockLight = level.getBrightness(LightLayer.BLOCK, this.at);
                int skyLight = level.getBrightness(LightLayer.SKY, this.at);
                // The brighter of the block and the one over it, as the fluid renderer has it.
                this.at.move(0, 1, 0);
                this.blockAround[i] = Math.max(blockLight, level.getBrightness(LightLayer.BLOCK, this.at));
                this.skyAround[i] = Math.max(skyLight, level.getBrightness(LightLayer.SKY, this.at));
            }
        }
        for (int i = 0; i < 9; i++) {
            even &= this.skyAround[i] < 0
                || this.skyAround[i] == this.skyAround[4] && this.blockAround[i] == this.blockAround[4];
        }
        if (even) {
            return false;
        }
        corners(this.skyAround, this.blockAround, this.sky, this.block);
        return true;
    }

    /** The means at the four corners, of levels round a block in rows of x; a sky level under 0 is a solid block. */
    static void corners(int[] skyAround, int[] blockAround, int[] sky, int[] block) {
        for (int corner = 0; corner < 4; corner++) {
            int first = (corner & 1) + (corner >> 1) * 3;
            int skySum = 0;
            int blockSum = 0;
            int count = 0;
            for (int k = 0; k < 4; k++) {
                int i = first + (k & 1) + (k >> 1) * 3;
                if (skyAround[i] >= 0) {
                    skySum += skyAround[i];
                    blockSum += blockAround[i];
                    count++;
                }
            }
            sky[corner] = skySum * 16 / count;
            block[corner] = blockSum * 16 / count;
        }
    }

    int blockAt(float x, float z) {
        return this.block[corner(x, z)];
    }

    int skyAt(float x, float z) {
        return this.sky[corner(x, z)];
    }

    /** The corner a vertex of the face stands on, by where in its block it is. */
    private static int corner(float x, float z) {
        return (x > 0.5f ? 1 : 0) + (z > 0.5f ? 2 : 0);
    }
}
