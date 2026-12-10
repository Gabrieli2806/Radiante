package com.g2806.radiante.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * The light of whatever the player holds: a torch, lantern, glowstone, a lava bucket. Vanilla has no such light;
 * the item only glows itself. Here it becomes a small point light where the item is held, bright in proportion
 * to the block's own light level, which the shaders sample like a block light.
 */
public final class HeldLight {

    /**
     * Radiance of a light level 15 item. A torch in the hand lit a cave several times wider than the same torch set
     * down; both now meet in the middle (BedrockPointLights.STRENGTH).
     */
    private static final float STRENGTH = 0.35f;
    /** How far a level 15 light reaches, in blocks; vanilla light fades out over the same distance. */
    private static final float REACH = 15.0f;

    private static final Vector4f NONE = new Vector4f(0.0f);

    private HeldLight() {
    }

    /**
     * Camera-relative position (xyz) and reach (w) of the light held in one hand; zero when that hand holds nothing
     * lit. Each hand is its own light, so a torch in each hand lights both sides. The light sits where the item is:
     * in first person where vanilla draws the hand holding it, lower right or lower left of the view; seen from
     * outside, at that hand beside the player's body; in VR, at the controller.
     */
    public static Vector4f position(Minecraft minecraft, Vec3 camera, float partialTicks, InteractionHand hand) {
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return NONE;
        }
        ItemStack held = shownStack(minecraft, player, hand);
        int level = levelOf(held);
        if (level <= 0) {
            return NONE;
        }
        Vec3 at = handPosition(minecraft, player, hand == InteractionHand.MAIN_HAND, partialTicks);
        if (minecraft.level != null) {
            var hit = minecraft.level.clip(new ClipContext(player.getEyePosition(partialTicks), at,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() == HitResult.Type.BLOCK) {
                // The estimated hand can lie inside a wall. Keep its 0.1-block light sphere on the visible side.
                at = hit.getLocation().add(hit.getDirection().getUnitVec3().scale(0.11));
            }
        }
        // A block lit by its faces reaches as far set down as the search for lights goes (vptLightRangeFade).
        float reach = pointLightOf(held) != null ? POINT_LIGHT_REACH
            : glowCastOf(held) != null ? GLOW_REACH : REACH * level / 15.0f;
        return new Vector4f((float) (at.x - camera.x), (float) (at.y - camera.y), (float) (at.z - camera.z), reach);
    }

    /** Where the hand holding an item is, in the world. */
    private static Vec3 handPosition(Minecraft minecraft, LocalPlayer player, boolean mainHand, float partialTicks) {
        // In VR the item is in the controller's hand, wherever that is.
        Vec3 vrHand = com.g2806.radiante.client.compat.vivecraft.VivecraftCompat.handPosition(
            mainHand ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
        if (vrHand != null) {
            return vrHand;
        }
        boolean rightArm = (player.getMainArm() == HumanoidArm.RIGHT) == mainHand;
        double side = rightArm ? 1.0 : -1.0;
        Vec3 eye = player.getEyePosition(partialTicks);
        Vec3 at;
        if (minecraft.options.getCameraType().isFirstPerson()) {
            // Vanilla places a held item about half a block to the side, half down and three quarters ahead of
            // the eye, turning with the view.
            Vec3 forward = player.getViewVector(partialTicks);
            // From the yaw alone, so looking straight up or down still has a side.
            Vec3 right = Vec3.directionFromRotation(0.0f, player.getViewYRot(partialTicks)).cross(UP).normalize();
            Vec3 up = right.cross(forward);
            // Lowered with the hand as vanilla lowers it (0.6 at most) while a stack is swapped and while an attack
            // recharges. Held where the item was, the light was left in the air as the torch went down: a speck of
            // orange where its flame had been, and the flame itself speckled, lit from a point it had left.
            at = eye.add(forward.scale(0.7)).add(right.scale(0.45 * side))
                .add(up.scale(-0.4 - 0.6 * handDrop(minecraft, mainHand, partialTicks)));
        } else {
            // A hanging arm's hand, beside the body and a little ahead of it.
            float bodyYaw = net.minecraft.util.Mth.rotLerp(partialTicks, player.yBodyRotO, player.yBodyRot);
            Vec3 forward = Vec3.directionFromRotation(0.0f, bodyYaw);
            Vec3 right = forward.cross(UP).normalize();
            at = eye.add(0.0, -0.95 * player.getScale(), 0.0).add(right.scale(0.4 * side)).add(forward.scale(0.15));
        }
        return at;
    }

    private static final Vec3 UP = new Vec3(0.0, 1.0, 0.0);

    /**
     * The stack drawn in a hand. In first person that is the one vanilla still shows: after a slot change the previous
     * stack lowers out of view before the new one comes up. Lit by the stack in the hand instead, a torch put away went
     * dark at once while it was still drawn for a few frames, its stick black and its flame a speckled square. The
     * light stays whole until the stack is swapped below the view: dimmed with the hand's height, it would also dip
     * at every swing, as vanilla lowers the hand while the attack recharges.
     * Seen from outside, and in VR, the stack held.
     */
    private static ItemStack shownStack(Minecraft minecraft, LocalPlayer player, InteractionHand hand) {
        if (firstPersonHands(minecraft)) {
            var hands = minecraft.gameRenderer.gameRenderState().levelRenderState.playerRenderState
                .firstPersonHandsAndItems;
            ItemStack shown = hand == InteractionHand.MAIN_HAND ? hands.mainHandItem : hands.offHandItem;
            if (shown != null) {
                return shown;
            }
        }
        return player.getItemInHand(hand);
    }

    /** How far vanilla has lowered the item in a hand, 0 in place to 1 out of view (FirstPersonHandsAndItemsRenderer). */
    private static float handDrop(Minecraft minecraft, boolean mainHand, float partialTicks) {
        if (!minecraft.gameRenderer.gameRenderState().levelRenderState.playerRenderState.hasPlayer) {
            return 0.0f;
        }
        var hands = minecraft.gameRenderer.gameRenderState().levelRenderState.playerRenderState.firstPersonHandsAndItems;
        float drop = mainHand
            ? hands.mainHandSwapScale * (1.0f - net.minecraft.util.Mth.lerp(partialTicks, hands.oldMainHandHeight, hands.mainHandHeight))
            : hands.offHandSwapScale * (1.0f - net.minecraft.util.Mth.lerp(partialTicks, hands.oldOffHandHeight, hands.offHandHeight));
        return Math.clamp(drop, 0.0f, 1.0f);
    }

    private static boolean firstPersonHands(Minecraft minecraft) {
        return minecraft.options.getCameraType().isFirstPerson()
            && minecraft.gameRenderer.gameRenderState().levelRenderState.playerRenderState.hasPlayer
            && !com.g2806.radiante.client.compat.vivecraft.VivecraftCompat.isVrActive();
    }

    /** Radiance (rgb) and 1 in w while the hand holds a lit item, all zero otherwise. */
    public static Vector4f color(Minecraft minecraft, InteractionHand hand) {
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return NONE;
        }
        ItemStack stack = shownStack(minecraft, player, hand);
        int level = levelOf(stack);
        if (level <= 0) {
            return NONE;
        }
        var multiplier = stack.getItem() instanceof BlockItem item ? BlockEmissionControls.forBlock(item.getBlock())
            : stack.is(Items.LAVA_BUCKET) ? BlockEmissionControls.forBlock("minecraft", "lava") : com.g2806.radiante.client.option.EmissionColor.WHITE;
        float[] pointLight = pointLightOf(stack);
        if (pointLight != null) {
            // The light the same block casts set down (BedrockPointLights), on the held light's scale: the shaders
            // multiply a placed one by (100 / 12) and the Emission Brightness, a held one by 16 and the Held Light
            // Brightness, both 12 by default.
            float scale = BedrockPointLights.CAST_STRENGTH * pointLight[3] * (100.0f / 12.0f) / 16.0f / 255.0f;
            return new Vector4f(pointLight[0] * scale * multiplier.red(), pointLight[1] * scale * multiplier.green(), pointLight[2] * scale * multiplier.blue(), 1.0f);
        }
        float[] cast = glowCastOf(stack);
        if (cast != null) {
            // A block that lights by the glow of its faces: the same glow, gathered into one light at the hand, and
            // w 2 so the shaders let it fall off with the square of the distance as the faces' light does.
            return new Vector4f(cast[0] * GLOW_CAST * multiplier.red(), cast[1] * GLOW_CAST * multiplier.green(),
                cast[2] * GLOW_CAST * multiplier.blue(), 2.0f);
        }
        return new Vector4f(tintOf(stack).mul(multiplier.red(), multiplier.green(), multiplier.blue()).mul(STRENGTH * level / 15.0f), 1.0f);
    }

    /**
     * What a block's glowing faces cast, as one light in the hand, for each unit of the mean their sprites cast
     * (EmissionTiles.authoredCast). Set by measure: a sealed room, the block set down and then held at the same
     * spot, the same patch of the far wall read both times (glowstone, a sea lantern, shroomlight, magma).
     */
    private static final float GLOW_CAST = 4.1f;
    private static final float GLOW_REACH = 16.0f;

    /** The sprites a light block's faces may be named by, after its own id. */
    private static final String[] FACE_SUFFIXES = {"", "_side", "_top", "_on", "_front_on", "_front"};

    /**
     * The mean light the faces of the held block cast set down (linear rgb), when they cast by an authored glow (a
     * Bedrock pack's, or the built-in values): glowstone, lamps, froglights, shroomlight, magma, a bucket of lava.
     * Null for anything else, which keeps the light of its light level.
     */
    private static float[] glowCastOf(ItemStack stack) {
        if (!com.g2806.radiante.client.pipeline.PipelineSettings.castsBedrockGlow()) {
            return null;
        }
        String namespace;
        String path;
        if (stack.is(Items.LAVA_BUCKET)) {
            namespace = "minecraft";
            path = "lava_still";
        } else if (stack.getItem() instanceof BlockItem blockItem) {
            var id = BuiltInRegistries.BLOCK.getKey(blockItem.getBlock());
            namespace = id.getNamespace();
            path = id.getPath();
        } else {
            return null;
        }
        float[] sum = new float[3];
        int found = 0;
        for (String name : new String[] {path, path.endsWith("_block") ? path.substring(0, path.length() - 6) : null}) {
            if (name == null) {
                continue;
            }
            for (String suffix : FACE_SUFFIXES) {
                float[] cast = EmissionTiles.authoredCast(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath(namespace, "block/" + name + suffix));
                if (cast != null) {
                    sum[0] += cast[0];
                    sum[1] += cast[1];
                    sum[2] += cast[2];
                    found++;
                }
            }
        }
        if (found == 0 || sum[0] + sum[1] + sum[2] <= 0.0f) {
            return null;
        }
        return new float[] {sum[0] / found, sum[1] / found, sum[2] / found};
    }

    /**
     * The colour of the light the held block casts when set down, when that is one of Bedrock's point lights and they
     * are cast; null otherwise. A torch, lantern or end rod then lights the same in the hand as on the
     * ground: the same colour, strength and fall-off, so walking into a cave and setting it down changes nothing.
     */
    private static float[] pointLightOf(ItemStack stack) {
        if (!com.g2806.radiante.client.pipeline.PipelineSettings.castsBedrockGlow()) {
            return null;
        }
        int[] pack = BedrockPointLights.packHeldColour(stack.getItem());
        if (pack != null) {
            // A shield with a torch on it (an enabled Bedrock pack's attachable) lights as that torch would.
            return new float[] {pack[0], pack[1], pack[2], 1.0f};
        }
        if (!(stack.getItem() instanceof BlockItem blockItem)) {
            return null;
        }
        return BedrockPointLights.heldPointLight(blockItem.getBlock());
    }

    /** Light level of a torch, for an item an enabled pack makes a light in the hand. */
    private static final int TORCH_LEVEL = 14;

    /**
     * A set down light has no reach but the inverse square law; the held one's fade (sampleOneHeldLight) starts this
     * far out, so within the 12 blocks a torch visibly lights it takes off under a few percent.
     */
    private static final float POINT_LIGHT_REACH = 40.0f;

    /** Whether this item has a dedicated held light, including while that light is switched off. */
    public static boolean isLightSource(ItemStack stack) {
        return levelOf(stack) > 0;
    }

    private static int levelOf(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        // An open flame goes out with the head under water: a torch, a candle, a campfire. A lantern, glowstone or a
        // redstone torch keeps its light.
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && isOpenFlame(stack) && player.isEyeInFluid(net.minecraft.tags.FluidTags.WATER)) {
            return 0;
        }
        if (stack.is(Items.LAVA_BUCKET)) {
            return 15;
        }
        if (BedrockPointLights.packHeldColour(stack.getItem()) != null) {
            return TORCH_LEVEL;
        }
        if (stack.getItem() instanceof BlockItem blockItem) {
            return blockItem.getBlock().defaultBlockState().getLightEmission();
        }
        return 0;
    }

    private static boolean isOpenFlame(ItemStack stack) {
        if (!(stack.getItem() instanceof BlockItem blockItem)) {
            return false;
        }
        var block = blockItem.getBlock();
        return (block instanceof net.minecraft.world.level.block.BaseTorchBlock
                && !(block instanceof net.minecraft.world.level.block.RedstoneTorchBlock))
            || block instanceof net.minecraft.world.level.block.CandleBlock
            || block instanceof net.minecraft.world.level.block.CampfireBlock;
    }

    private static Vector3f tintOf(ItemStack stack) {
        int[] pack = BedrockPointLights.packHeldColour(stack.getItem());
        if (pack != null) {
            return new Vector3f(pack[0] / 255.0f, pack[1] / 255.0f, pack[2] / 255.0f);
        }
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (id.contains("soul")) {
            return new Vector3f(0.45f, 0.85f, 1.0f);
        }
        if (id.contains("redstone")) {
            return new Vector3f(1.0f, 0.25f, 0.15f);
        }
        if (id.contains("sea_lantern") || id.contains("end_rod") || id.contains("froglight")
            || id.contains("beacon") || id.contains("conduit")) {
            return new Vector3f(0.9f, 0.95f, 1.0f);
        }
        if (id.contains("lava") || id.contains("magma")) {
            return new Vector3f(1.0f, 0.5f, 0.2f);
        }
        return new Vector3f(1.0f, 0.7f, 0.35f);
    }
}
