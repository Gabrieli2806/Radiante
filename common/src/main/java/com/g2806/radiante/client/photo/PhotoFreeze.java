package com.g2806.radiante.client.photo;

import com.g2806.radiante.compat.VersionCompat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Photo Mode holds the world still, for this player alone. In a world of one's own the game simply pauses. On a
 * server (or a world open to LAN) it cannot: everyone else plays on, so only this client stops. Its world is not
 * ticked, and what the server sends about it is kept and handled when the world is let go, in the order it came.
 *
 * <p>The player's character stays on the server meanwhile. It answers as one standing still does, and in the air it
 * first comes down, unseen in the picture: a server throws out a player who hangs in the air. Being hurt ends Photo
 * Mode, as the player cannot see it coming.
 */
public final class PhotoFreeze {

    /** A packet waiting for its turn (PacketProcessorMixins). */
    public interface Held {
        void radiante$handle();
    }

    /** So many packets are minutes of a crowded server; more would only fill the memory. */
    private static final int MOST_HELD = 300_000;
    /** How long a push (a wind charge, a fishing rod) is followed when it does not end on the ground, in ticks. */
    private static final int PUSH_TICKS = 40;

    private static boolean frozen;
    private static final ArrayDeque<Held> HELD = new ArrayDeque<>();
    private static boolean replaying;

    private static final List<Body> BODIES = new ArrayList<>();
    private static final Map<Entity, EntityRenderState> SHOWN_STATES = new HashMap<>();
    private static boolean bodiesShown;
    private static int pushTicks;

    private PhotoFreeze() {
    }

    /** True while Photo Mode holds the world still, whichever way. */
    public static boolean isFrozen() {
        return frozen && PhotoMode.isActive();
    }

    /** True while the world held still is one that goes on without this client. */
    public static boolean holdsServer(Minecraft minecraft) {
        return isFrozen() && minecraft.level != null && minecraft.player != null && sharesWorld(minecraft);
    }

    /** True on a server and in a world open to LAN, which do not pause for one player. */
    public static boolean sharesWorld(Minecraft minecraft) {
        return !minecraft.hasSingleplayerServer() || minecraft.getSingleplayerServer().isPublished();
    }

    static void set(boolean freeze) {
        frozen = freeze;
    }

    // ---- the packets

    /** Once a frame, before the packets that came in are handled: the ones kept go first. */
    public static void beforePackets(Minecraft minecraft) {
        if (!HELD.isEmpty() && !holdsServer(minecraft)) {
            replay();
        }
    }

    private static void replay() {
        if (replaying) {
            return;
        }
        replaying = true;
        try {
            // One that fails is reported by its own handler, as ever, or ends the game as it would have.
            for (Held held = HELD.poll(); held != null; held = HELD.poll()) {
                held.radiante$handle();
            }
        } finally {
            replaying = false;
        }
    }

    public static int heldPackets() {
        return HELD.size();
    }

    /** Whether a packet about to be handled is kept for later, or not wanted at all, instead. */
    public static boolean takes(Held held, PacketListener listener, Packet<?> packet) {
        // The server's own packets come through here too, on its thread: nothing is read before this.
        if (!(listener instanceof ClientPacketListener) || replaying) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (PhotoMode.isActive() && minecraft.player != null) {
            if (hurts(packet, minecraft.player)) {
                PhotoMode.leave(minecraft, "message.radiante.photo_hurt");
            } else if (holdsServer(minecraft)) {
                if (endsWorld(packet)) {
                    PhotoMode.leave(minecraft, null);
                } else if (HELD.size() >= MOST_HELD) {
                    PhotoMode.leave(minecraft, "message.radiante.photo_too_long");
                }
            }
        }
        if (!holdsServer(minecraft)) {
            // Let go while the queue is being worked through: what was kept still comes before this one.
            if (!HELD.isEmpty()) {
                replay();
            }
            return false;
        }
        if (concernsPlayerOnly(packet, minecraft.player)) {
            return false;
        }
        if (!isMomentary(packet)) {
            HELD.add(held);
        }
        return true;
    }

    private static boolean hurts(Packet<?> packet, LocalPlayer player) {
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> part : bundle.subPackets()) {
                if (hurts(part, player)) {
                    return true;
                }
            }
            return false;
        }
        return packet instanceof ClientboundDamageEventPacket damage && damage.entityId() == player.getId()
            || packet instanceof ClientboundSetHealthPacket health && health.getHealth() < player.getHealth();
    }

    /** The world the photo is of ends with it: death, another dimension, another server behind the same one. */
    private static boolean endsWorld(Packet<?> packet) {
        return packet instanceof ClientboundRespawnPacket || packet instanceof ClientboundLoginPacket
            || packet instanceof ClientboundStartConfigurationPacket
            || packet instanceof ClientboundPlayerCombatKillPacket;
    }

    /** What the server asks of this client or does to its character, which goes on: nothing of it is seen. */
    private static boolean concernsPlayerOnly(Packet<?> packet, LocalPlayer player) {
        if (VersionCompat.pushes(packet, player)) {
            pushTicks = PUSH_TICKS;
            return true;
        }
        return packet instanceof ClientboundPingPacket || packet instanceof ClientboundPongResponsePacket
            || packet instanceof ClientboundSetHealthPacket || packet instanceof ClientboundPlayerPositionPacket
            || packet instanceof ClientboundPlayerRotationPacket || packet instanceof ClientboundPlayerAbilitiesPacket
            || packet instanceof ClientboundResourcePackPushPacket
            || packet instanceof ClientboundResourcePackPopPacket;
    }

    /** Sounds, particles and gestures: gone by the time the world is let go, and all at once if they were kept. */
    private static boolean isMomentary(Packet<?> packet) {
        return packet instanceof ClientboundSoundPacket || packet instanceof ClientboundSoundEntityPacket
            || packet instanceof ClientboundLevelParticlesPacket || packet instanceof ClientboundExplodePacket
            || packet instanceof ClientboundHurtAnimationPacket || VersionCompat.isSwing(packet)
            // A jukebox plays on.
            || packet instanceof ClientboundLevelEventPacket event
                && event.getType() != LevelEvent.SOUND_PLAY_JUKEBOX_SONG
                && event.getType() != LevelEvent.SOUND_STOP_JUKEBOX_SONG;
    }

    // ---- the ticks a paused game leaves out

    /** At the end of a client tick the pause kept from the world. */
    public static void afterPausedTick(Minecraft minecraft) {
        if (!isFrozen() || minecraft.level == null) {
            return;
        }
        if (PhotoMode.isFollowingSky()) {
            // The photo's time of day or weather has changed: the camera reads the sky anew, and nothing else moves.
            minecraft.gameRenderer.tick();
        }
        if (!holdsServer(minecraft)) {
            return;
        }
        // The connection is served from here, and may end.
        minecraft.gameMode.tick();
        if (!holdsServer(minecraft)) {
            return;
        }
        LocalPlayer player = minecraft.player;
        comeDown(minecraft, player);
        if (!player.isRemoved()) {
            VersionCompat.sendChanges(player);
        }
        player.connection.send(ServerboundClientTickEndPacket.INSTANCE);
    }

    private static void comeDown(Minecraft minecraft, LocalPlayer player) {
        Entity root = player.getRootVehicle();
        if (pushTicks > 0) {
            pushTicks--;
        } else if (!isFalling(player, root)) {
            return;
        }
        if (BODIES.isEmpty()) {
            float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            keep(minecraft, root, partialTick);
            for (Entity passenger : root.getIndirectPassengers()) {
                keep(minecraft, passenger, partialTick);
            }
        }
        minecraft.level.tickNonPassenger(root);
        if (root.onGround()) {
            pushTicks = 0;
        }
    }

    private static boolean isFalling(LocalPlayer player, Entity root) {
        if (root.onGround() || root.isInWater() || root.isInLava() || root.isNoGravity()) {
            return false;
        }
        if (root != player) {
            return root.isLocalInstanceAuthoritative() && !root.isFlyingVehicle();
        }
        return !player.getAbilities().flying && !player.isFallFlying() && !player.onClimbable()
            && !player.isSleeping() && !player.isSpectator() && !player.hasEffect(MobEffects.LEVITATION);
    }

    private static void keep(Minecraft minecraft, Entity entity, float partialTick) {
        SHOWN_STATES.put(entity, minecraft.getEntityRenderDispatcher().extractEntity(entity, partialTick));
        BODIES.add(new Body(entity));
    }

    /** How an entity that came down since is drawn: as it was when the world stopped. Null for any other. */
    public static EntityRenderState shownState(Entity entity) {
        return SHOWN_STATES.isEmpty() ? null : SHOWN_STATES.get(entity);
    }

    /** Before a frame is drawn: whoever came down stands where the photo has them. */
    public static void showBodies() {
        if (!BODIES.isEmpty() && !bodiesShown) {
            bodiesShown = true;
            BODIES.forEach(Body::swap);
        }
    }

    /** Before the game goes on: they are where the server knows them again, and once let go they stay there. */
    public static void restoreBodies() {
        if (bodiesShown) {
            bodiesShown = false;
            BODIES.forEach(Body::swap);
        }
        if (!BODIES.isEmpty() && !isFrozen()) {
            BODIES.clear();
            SHOWN_STATES.clear();
            pushTicks = 0;
        }
    }

    /** The place an entity is not at now: the photo's while the game runs, the real one while a frame is drawn. */
    private static final class Body {
        private final Entity entity;
        private Vec3 position;
        private AABB box;
        private final double[] before = new double[6];
        private final float[] angles = new float[8];

        Body(Entity entity) {
            this.entity = entity;
            this.position = entity.position();
            this.box = entity.getBoundingBox();
            read(this.before, this.angles);
        }

        void swap() {
            Vec3 otherPosition = this.entity.position();
            AABB otherBox = this.entity.getBoundingBox();
            double[] otherBefore = new double[this.before.length];
            float[] otherAngles = new float[this.angles.length];
            read(otherBefore, otherAngles);

            this.entity.setPosRaw(this.position.x, this.position.y, this.position.z);
            this.entity.setBoundingBox(this.box);
            write();

            this.position = otherPosition;
            this.box = otherBox;
            System.arraycopy(otherBefore, 0, this.before, 0, otherBefore.length);
            System.arraycopy(otherAngles, 0, this.angles, 0, otherAngles.length);
        }

        private void read(double[] places, float[] turns) {
            places[0] = this.entity.xo;
            places[1] = this.entity.yo;
            places[2] = this.entity.zo;
            places[3] = this.entity.xOld;
            places[4] = this.entity.yOld;
            places[5] = this.entity.zOld;
            turns[0] = this.entity.getYRot();
            turns[1] = this.entity.getXRot();
            turns[2] = this.entity.yRotO;
            turns[3] = this.entity.xRotO;
            if (this.entity instanceof LivingEntity living) {
                turns[4] = living.yBodyRot;
                turns[5] = living.yBodyRotO;
                turns[6] = living.yHeadRot;
                turns[7] = living.yHeadRotO;
            }
        }

        private void write() {
            this.entity.xo = this.before[0];
            this.entity.yo = this.before[1];
            this.entity.zo = this.before[2];
            this.entity.xOld = this.before[3];
            this.entity.yOld = this.before[4];
            this.entity.zOld = this.before[5];
            this.entity.setYRot(this.angles[0]);
            this.entity.setXRot(this.angles[1]);
            this.entity.yRotO = this.angles[2];
            this.entity.xRotO = this.angles[3];
            if (this.entity instanceof LivingEntity living) {
                living.yBodyRot = this.angles[4];
                living.yBodyRotO = this.angles[5];
                living.yHeadRot = this.angles[6];
                living.yHeadRotO = this.angles[7];
            }
        }
    }
}
