package com.example.crystals;

import com.g2806.radiante.api.RadianteAddons;
import com.g2806.radiante.api.RadianteGeometry;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** A ring of crystals around the player, traced by Radiante, with its options in Radiante's settings. */
public final class Crystals implements ClientModInitializer {

    private static final Identifier SOLID = Identifier.withDefaultNamespace("textures/block/amethyst_block.png");
    private static final Identifier GLASS = Identifier.withDefaultNamespace("textures/block/purple_stained_glass.png");

    /** The corners of a cube's six faces, four a face. */
    private static final float[][] CUBE = {
        {-1, -1, -1}, {-1, 1, -1}, {1, 1, -1}, {1, -1, -1},
        {1, -1, 1}, {1, 1, 1}, {-1, 1, 1}, {-1, -1, 1},
        {-1, -1, 1}, {-1, 1, 1}, {-1, 1, -1}, {-1, -1, -1},
        {1, -1, -1}, {1, 1, -1}, {1, 1, 1}, {1, -1, 1},
        {-1, 1, -1}, {-1, 1, 1}, {1, 1, 1}, {1, 1, -1},
        {-1, -1, 1}, {-1, -1, -1}, {1, -1, -1}, {1, -1, 1}};
    private static final float[][] UV = {{0, 1}, {0, 0}, {1, 0}, {1, 1}};

    private static RadianteAddons.Setting<Boolean> show;
    private static RadianteAddons.Setting<Integer> count;
    private static RadianteAddons.Setting<String> look;

    @Override
    public void onInitializeClient() {
        // 1. The options, under Addons in Radiante's settings. Radiante draws, saves and resets them.
        RadianteAddons.Addon addon = RadianteAddons.register("crystals", Component.translatable("crystals.name"));
        show = addon.toggle("show", Component.translatable("crystals.show"),
            Component.translatable("crystals.show.tooltip"), true);
        count = addon.slider("count", Component.translatable("crystals.count"),
            Component.translatable("crystals.count.tooltip"), 1, 16, 1, 8);
        look = addon.cycle("look", Component.translatable("crystals.look"),
            Component.translatable("crystals.look.tooltip"), List.of("solid", "glass", "ghost"), "solid",
            value -> Component.translatable("crystals.look." + value));

        // 2. The geometry: called every frame while the world is ray traced.
        RadianteGeometry.register("crystals:ring", Crystals::ring);
    }

    private static void ring(RadianteGeometry.Sink sink) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!show.get() || minecraft.player == null || minecraft.level == null) {
            return;
        }
        VertexConsumer quads = switch (look.get()) {
            case "glass" -> sink.quads(GLASS, RadianteGeometry.Alpha.TRANSLUCENT);
            case "ghost" -> sink.quads(SOLID, RadianteGeometry.Alpha.DITHERED);
            default -> sink.quads(SOLID, RadianteGeometry.Alpha.OPAQUE);
        };
        int opacity = look.get().equals("ghost") ? 110 : 255;
        // Between two ticks, so that it turns smoothly at any frame rate.
        float time = minecraft.level.getGameTime() % 24000 + sink.partialTick();
        // Positions are given from the camera, not from the world's origin.
        Vec3 middle = minecraft.player.getPosition(sink.partialTick()).add(0.0, 1.1, 0.0).subtract(sink.camera());
        for (int i = 0; i < count.get(); i++) {
            double angle = time * 0.03 + i * Math.PI * 2.0 / count.get();
            Vec3 at = middle.add(Math.cos(angle) * 1.8, Math.sin(time * 0.08 + i) * 0.15, Math.sin(angle) * 1.8);
            cube(quads, at, 0.16F, time * 0.06F + i, opacity);
        }
    }

    private static void cube(VertexConsumer quads, Vec3 at, float size, float turn, int opacity) {
        float cos = (float) Math.cos(turn) * size;
        float sin = (float) Math.sin(turn) * size;
        for (int i = 0; i < CUBE.length; i++) {
            float[] corner = CUBE[i];
            float x = corner[0] * cos - corner[2] * sin;
            float z = corner[0] * sin + corner[2] * cos;
            quads.addVertex((float) at.x + x, (float) at.y + corner[1] * size * 1.6F, (float) at.z + z)
                .setColor(255, 255, 255, opacity).setUv(UV[i % 4][0], UV[i % 4][1]);
        }
    }
}
