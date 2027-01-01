package com.g2806.radiante.client.render;

import com.g2806.radiante.client.option.Options;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Fireflies at night in forests and swamps, each of which lights the grass round it. They are Minecraft's own firefly
 * particles, so a resource pack's look is kept, with a small light in each that comes and goes as the particle does.
 *
 * <p>They keep in a few groups, over tall grass, by water and most of all round firefly bushes. A group stays where it is
 * until the player leaves it behind or the day comes. Spread evenly, and without a light of their own, the few specks in
 * view read as noise.
 */
public final class Fireflies {

    private static final int MOST_GROUPS = 5;
    private static final int MOST_IN_GROUP = 6;
    /** Where a group may settle, in blocks from the player, how far off it is given up, and how far its fireflies stray. */
    private static final int NEAREST = 4;
    private static final int FARTHEST = 30;
    private static final double GIVEN_UP = 44.0;
    private static final double GROUP_REACH = 3.5;
    /** Tries a tick for a place for a new group: some seconds until the first ones, and no search that is felt. */
    private static final int TRIES = 4;
    /** How bright each is, in torches, and how large its light. */
    private static final float STRENGTH = 0.035f;
    private static final float RADIUS = 0.06f;
    private static final int ID_SALT = 0x3F1E57A1;

    private static final class Firefly {
        final Particle particle;
        final int id;
        Vec3 before;
        Vec3 now;
        int age;

        Firefly(Particle particle, int id) {
            this.particle = particle;
            this.id = id;
            this.now = placeOf(particle);
            this.before = this.now;
        }

        /** The particle's own fade: in over the first third of its life, out over the last half. */
        float glow(float partial) {
            float share = Math.clamp((this.age + partial) / Math.max(this.particle.getLifetime(), 1), 0.0f, 1.0f);
            return Math.min(Math.min(share / 0.3f, (1.0f - share) / 0.5f), 1.0f);
        }
    }

    private record Group(Vec3 centre, List<Firefly> fireflies) {
    }

    private static final List<Group> GROUPS = new ArrayList<>();
    private static ClientLevel level;
    private static int nextId;
    private static PBRVertexWriter writer;

    private Fireflies() {
    }

    /** Where a particle is drawn: over the middle of the bottom of its box. */
    private static Vec3 placeOf(Particle particle) {
        net.minecraft.world.phys.AABB box = particle.getBoundingBox();
        return new Vec3((box.minX + box.maxX) * 0.5, box.minY, (box.minZ + box.maxZ) * 0.5);
    }

    /** Once a client tick, after the particles have moved. */
    public static void tick(Minecraft minecraft) {
        ClientLevel world = minecraft.level;
        if (world != level) {
            level = world;
            GROUPS.clear();
        }
        if (world == null || minecraft.player == null || minecraft.isPaused()) {
            return;
        }
        for (Group group : GROUPS) {
            for (Iterator<Firefly> each = group.fireflies().iterator(); each.hasNext();) {
                Firefly firefly = each.next();
                if (!firefly.particle.isAlive()) {
                    each.remove();
                    continue;
                }
                firefly.before = firefly.now;
                firefly.now = placeOf(firefly.particle);
                firefly.age++;
            }
        }
        Vec3 eye = minecraft.player.getEyePosition();
        boolean out = Options.fireflies && RadianteRenderer.isRayTracingEnabled() && !world.isRaining()
            && minecraft.options.particles().get() != ParticleStatus.MINIMAL;
        // A group whose time is over makes no new ones; those there are fade as they would.
        GROUPS.removeIf(group -> group.fireflies().isEmpty()
            && (!out || group.centre().distanceTo(eye) > GIVEN_UP || !isDark(world, BlockPos.containing(group.centre()))));
        if (!out) {
            return;
        }
        RandomSource random = world.getRandom();
        for (int i = 0; i < TRIES && GROUPS.size() < MOST_GROUPS; i++) {
            Vec3 place = placeFor(world, eye, random);
            if (place != null) {
                GROUPS.add(new Group(place, new ArrayList<>()));
            }
        }
        for (Group group : GROUPS) {
            if (group.fireflies().size() < MOST_IN_GROUP && random.nextInt(12) == 0
                && group.centre().distanceTo(eye) <= GIVEN_UP) {
                Vec3 at = group.centre().add((random.nextDouble() * 2.0 - 1.0) * GROUP_REACH, random.nextDouble() * 1.3,
                    (random.nextDouble() * 2.0 - 1.0) * GROUP_REACH);
                BlockPos pos = BlockPos.containing(at);
                if (!world.getBlockState(pos).isAir() || !isDark(world, pos)) {
                    continue;
                }
                Particle particle = minecraft.particleEngine.createParticle(ParticleTypes.FIREFLY, at.x, at.y, at.z, 0.0, 0.0,
                    0.0);
                if (particle instanceof SingleQuadParticle speck) {
                    // At its full glow the pale sprite is white; the light it casts is not.
                    speck.setColor(0.62f, 0.9f, 0.18f);
                    group.fireflies().add(new Firefly(particle, ID_SALT + nextId++ * 31));
                }
            }
        }
    }

    /** A place on open ground for a group, or null: this try found none that fireflies would choose. */
    private static Vec3 placeFor(ClientLevel world, Vec3 eye, RandomSource random) {
        double angle = random.nextDouble() * Math.PI * 2.0;
        double far = NEAREST + random.nextDouble() * (FARTHEST - NEAREST);
        int x = (int) Math.floor(eye.x + Math.cos(angle) * far);
        int z = (int) Math.floor(eye.z + Math.sin(angle) * far);
        BlockPos ground = new BlockPos(x, world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        if (Math.abs(ground.getY() - eye.y) > 16.0 || !isDark(world, ground)) {
            return null;
        }
        int liked = 0;
        boolean bush = false;
        for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-2, -1, -2), ground.offset(2, 1, 2))) {
            BlockState state = world.getBlockState(pos);
            if (state.is(Blocks.FIREFLY_BUSH)) {
                bush = true;
            } else if (state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN)
                || state.is(Blocks.LARGE_FERN) || state.getFluidState().is(FluidTags.WATER)) {
                liked++;
            }
        }
        var biome = world.getBiome(ground);
        boolean home = biome.is(BiomeTags.IS_FOREST) || biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP);
        // Two groups in one place would be one twice as thick.
        Vec3 place = Vec3.atBottomCenterOf(ground).add(0.0, 0.3, 0.0);
        if (!bush && (!home || liked < 3)
            || GROUPS.stream().anyMatch(group -> group.centre().distanceTo(place) < GROUP_REACH * 2.0)) {
            return null;
        }
        return place;
    }

    /** Night, under the open sky or the leaves, and no lamp near. */
    private static boolean isDark(ClientLevel world, BlockPos pos) {
        return world.getMaxLocalRawBrightness(pos) <= 7 && world.getBrightness(LightLayer.BLOCK, pos) <= 6
            && world.getBrightness(LightLayer.SKY, pos) >= 8;
    }

    /** Queues the lights for the frame. */
    static void collect(Minecraft minecraft, float partial) {
        if (GROUPS.isEmpty() || !Options.fireflies) {
            return;
        }
        int texture = TextureTracker.idOf(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_PARTICLES);
        if (writer == null) {
            writer = new PBRVertexWriter(8);
        }
        for (Group group : GROUPS) {
            for (Firefly firefly : group.fireflies()) {
                float glow = firefly.glow(partial);
                if (glow < 0.05f) {
                    continue;
                }
                writer.reset();
                writer.textureId(texture).coordinate(NativeGeometry.COORDINATE_WORLD);
                writer.pointLight(0.0f, 0.0f, 0.0f, 190, 255, 70, BedrockPointLights.CAST_STRENGTH * STRENGTH * glow, RADIUS);
                writer.finish();
                Vec3 at = firefly.before.lerp(firefly.now, partial);
                EntityManager.PENDING.add(new EntityManager.PendingEntity(firefly.id, at.x, at.y, at.z,
                    EntityManager.RAY_TRACING_WORLD, List.of(new EntityManager.PendingLayer(
                        NativeGeometry.GEOMETRY_TYPE_WORLD_TRANSPARENT, texture, writer.vertexCount(),
                        EntityUpload.copyVertices(writer), "Entity"))));
            }
        }
    }
}
