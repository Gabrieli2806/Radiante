package com.g2806.radiante.client.render;

import com.g2806.radiante.client.option.Options;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;

/**
 * Snow on animals, monsters and players: how much of it lies on each, by how long it has stood in the snowfall. It settles
 * over a minute and a half under the open sky, goes under a roof, sooner beside a fire, and at once in water or in flames; a
 * run or a blow shakes it off. The shader lays it on what looks up of the body, in pixels of its own texture
 * (fluxSnowOnBody in world/flux/flux_weather.glsl); the amount goes with the instance, so models stay shared.
 */
public final class EntitySnow {

    /** In place of an amount: a chest, a bed or a sign, which stands in the world as a block and takes its snow. */
    static final float AS_BLOCK = -1.0f;

    private static final double RANGE = 64.0;
    /** Ticks between two looks at a body; each has its own turn. */
    private static final int EVERY = 10;
    private static final float SETTLE_SECONDS = 90.0f;
    private static final float MELT_SECONDS = 60.0f;
    /** Beside a campfire or a furnace at work, by the light it casts there. */
    private static final float WARM_SECONDS = 10.0f;
    private static final int WARM_LIGHT = 12;
    /** What stays on a body that runs, how fast the rest goes, and from what speed on it runs, in blocks a tick. */
    private static final float RUNNING = 0.2f;
    private static final float SHAKEN_A_SECOND = 0.35f;
    private static final double RUN_SPEED = 0.17;
    /** What a blow leaves of it. */
    private static final float AFTER_BLOW = 0.35f;
    /** One first seen this far off has been standing there; a nearer one has just come. */
    private static final double BEEN_THERE = 20.0;

    private static final class Body {
        float amount;
        boolean hurt;
        int seen;
    }

    private static final Map<Integer, Body> BODIES = new HashMap<>();
    private static ClientLevel lastLevel;
    private static int ticks;

    private EntitySnow() {
    }

    /** Each client tick. */
    public static void tick(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        if (minecraft.isPaused()) {
            return;
        }
        if (level != lastLevel) {
            BODIES.clear();
            lastLevel = level;
        }
        boolean snowing = level != null && level.getRainLevel(1.0f) > 0.2f;
        if (level == null || !isOn() || minecraft.player == null || !snowing && BODIES.isEmpty()) {
            BODIES.clear();
            return;
        }
        ticks++;
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living)) {
                continue;
            }
            Body body = BODIES.get(entity.getId());
            if (body != null) {
                blow(level, living, body);
            }
            if ((ticks + entity.getId()) % EVERY != 0 || entity.distanceToSqr(minecraft.player) > RANGE * RANGE) {
                continue;
            }
            boolean falls = snowing && snowFallsOn(level, living);
            if (body == null) {
                if (!falls || staysBare(living)) {
                    continue;
                }
                body = new Body();
                if (entity.distanceToSqr(minecraft.player) > BEEN_THERE * BEEN_THERE) {
                    body.amount = 0.45f + 0.4f * ((entity.getId() * 0x9E3779B9 >>> 24) / 255.0f);
                }
                BODIES.put(entity.getId(), body);
            }
            body.seen = ticks;
            boolean gone = entity.isInWater() || entity.isInLava() || entity.isOnFire() || staysBare(living);
            boolean runs = entity.getDeltaMovement().horizontalDistance() > RUN_SPEED || moved(entity) > RUN_SPEED;
            boolean warm = level.getBrightness(LightLayer.BLOCK, entity.blockPosition()) >= WARM_LIGHT;
            float before = body.amount;
            body.amount = gone ? 0.0f : next(before, EVERY / 20.0f, falls, warm, runs);
            if (runs && before - body.amount > 0.02f) {
                shake(level, living, 2);
            }
        }
        if (ticks % 40 == 0) {
            for (Iterator<Body> each = BODIES.values().iterator(); each.hasNext();) {
                Body body = each.next();
                if (ticks - body.seen > 100 || body.amount <= 0.0f && !snowing) {
                    each.remove();
                }
            }
        }
    }

    /** How much lies there after these seconds. */
    static float next(float amount, float seconds, boolean falls, boolean warm, boolean runs) {
        float next = amount;
        if (warm) {
            next -= seconds / WARM_SECONDS;
        } else if (falls) {
            next += seconds / SETTLE_SECONDS;
        } else {
            next -= seconds / MELT_SECONDS;
        }
        if (runs && next > RUNNING) {
            next = Math.max(RUNNING, next - seconds * SHAKEN_A_SECOND);
        }
        return Math.max(0.0f, Math.min(1.0f, next));
    }

    static boolean isOn() {
        return Options.snowOnCreatures && Options.snowAccumulation && RadianteRenderer.isRayTracingEnabled();
    }

    /** How much snow lies on the entity with this id, 0 to 1. */
    static float on(int entityId) {
        Body body = BODIES.isEmpty() ? null : BODIES.get(entityId);
        return body == null ? 0.0f : body.amount;
    }

    private static void blow(ClientLevel level, LivingEntity entity, Body body) {
        boolean hurt = entity.hurtTime > 0;
        if (hurt && !body.hurt && body.amount > 0.05f) {
            shake(level, entity, 4 + Math.round(body.amount * 8.0f));
            body.amount *= AFTER_BLOW;
        }
        body.hurt = hurt;
    }

    private static void shake(ClientLevel level, LivingEntity entity, int flakes) {
        for (int i = 0; i < flakes; i++) {
            level.addParticle(ParticleTypes.SNOWFLAKE, entity.getRandomX(0.6), entity.getY() + entity.getBbHeight() * 0.9,
                entity.getRandomZ(0.6), (entity.getRandom().nextDouble() - 0.5) * 0.1, 0.03,
                (entity.getRandom().nextDouble() - 0.5) * 0.1);
        }
    }

    /** Others' movement is known only from where they were a tick ago. */
    private static double moved(Entity entity) {
        double x = entity.getX() - entity.xOld;
        double z = entity.getZ() - entity.zOld;
        return Math.sqrt(x * x + z * z);
    }

    private static boolean snowFallsOn(ClientLevel level, Entity entity) {
        BlockPos head = BlockPos.containing(entity.getX(), entity.getBoundingBox().maxY + 0.1, entity.getZ());
        return level.canSeeSky(head)
            && level.getBiome(head).value().getPrecipitationAt(head, level.getSeaLevel()) == Biome.Precipitation.SNOW;
    }

    /** Snowy or white already, too hot for it, or not there to be seen. */
    private static boolean staysBare(LivingEntity entity) {
        EntityType<?> type = entity.getType();
        return entity.isInvisible() || entity.fireImmune() || entity instanceof ArmorStand || entity.isSpectator()
            || type == EntityTypes.SNOW_GOLEM || type == EntityTypes.STRAY || type == EntityTypes.POLAR_BEAR
            || type == EntityTypes.VEX || type == EntityTypes.ALLAY || type == EntityTypes.GLOW_SQUID;
    }
}
