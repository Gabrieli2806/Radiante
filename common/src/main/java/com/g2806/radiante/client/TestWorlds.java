package com.g2806.radiante.client;

import com.g2806.radiante.platform.RadiantePlatform;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The worlds the settings' Debug section makes for looking at the renderer: the gallery of rooms, the one of every
 * block ({@link Showcase}) and one with real terrain for the biome tour ({@link BiomeTour}). They are opened from the
 * title screen and are worlds of their own, so nothing is ever built in a world the player made.
 *
 * <p>Each is an ordinary creative world in the player's list, made once and opened again afterwards. A file in it says
 * that Radiante made it: a world that only happens to have the name is left alone, and another name is taken.
 */
public final class TestWorlds {

    public enum Kind {
        ROOMS("Radiante Showcase"),
        BLOCKS("Radiante Block Gallery"),
        BIOMES("Radiante Biome Tour");

        /** The world's name and folder. */
        final String world;

        Kind(String world) {
            this.world = world;
        }

        boolean flat() {
            return this != BIOMES;
        }
    }

    private static final String KIND = "kind";
    /** The version whose gallery stands in the world: another one lays its rooms and blocks out anew. */
    private static final String BUILT = "built";

    /** The world being opened, until the player stands in it. */
    private static Kind opening;
    private static String openingFolder;

    /** What the world being played is, looked up once for each server. */
    private static MinecraftServer known;
    private static Kind knownKind;

    private TestWorlds() {
    }

    /** Opens the world of a kind, made first if there is none yet. Only from outside a world. */
    public static void open(Minecraft minecraft, Kind kind) {
        if (minecraft.level != null) {
            return;
        }
        String name = kind.world;
        for (int number = 2; minecraft.getLevelSource().levelExists(name) && kindOf(folder(minecraft, name)) != kind;
            number++) {
            name = kind.world + " " + number;
        }
        opening = kind;
        openingFolder = name;
        if (minecraft.getLevelSource().levelExists(name)) {
            minecraft.createWorldOpenFlows().openWorld(name, () -> {
                opening = null;
                minecraft.gui.setScreen(new TitleScreen());
            });
            return;
        }
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT,
            true, WorldDataConfiguration.DEFAULT);
        // Always the same seed, so that two versions of Radiante can be compared on the same view.
        minecraft.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(2806L, false, false),
            registries -> kind.flat()
                ? registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value()
                    .createWorldDimensions()
                : WorldPresets.createNormalWorldDimensions(registries),
            new TitleScreen());
    }

    /** Every client tick: once the player stands in the world that was opened, what belongs in it is built. */
    static void tick(Minecraft minecraft) {
        if (opening == null) {
            return;
        }
        MinecraftServer server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null || minecraft.level == null) {
            return;
        }
        Kind kind = opening;
        opening = null;
        Path root = root(server);
        if (!root.getFileName().toString().equals(openingFolder)) {
            // It was not opened after all, and the player went into another world.
            return;
        }
        Properties said = read(root);
        String version = RadiantePlatform.INSTANCE.modVersion();
        if (version.equals(said.getProperty(BUILT))) {
            return;
        }
        boolean fresh = said.getProperty(KIND) == null;
        said.setProperty(KIND, kind.name());
        if (!write(root, said)) {
            return;
        }
        known = null;
        if (fresh) {
            // The light stays as it is while a picture is looked at, and nothing walks into it.
            Showcase.run(server, server.overworld(), List.of("gamerule advance_time false",
                "gamerule advance_weather false", "gamerule spawn_mobs false", "time set 6000"));
        }
        build(minecraft, server, kind);
    }

    /** Lays the gallery of the world being played out again, for one that was changed or broken. */
    public static void rebuild(Minecraft minecraft) {
        MinecraftServer server = minecraft.getSingleplayerServer();
        Kind kind = current(minecraft);
        if (server != null && kind != null && kind.flat()) {
            build(minecraft, server, kind);
        }
    }

    private static void build(Minecraft minecraft, MinecraftServer server, Kind kind) {
        if (kind == Kind.BIOMES) {
            built(server);
            minecraft.player.sendSystemMessage(Component.translatable("message.radiante.biome.ready"));
            return;
        }
        Showcase.build(minecraft, server, kind == Kind.BLOCKS, Showcase.ORIGIN, () -> built(server));
    }

    private static void built(MinecraftServer server) {
        Path root = root(server);
        Properties said = read(root);
        said.setProperty(BUILT, RadiantePlatform.INSTANCE.modVersion());
        write(root, said);
    }

    /** Which of these worlds is being played; null in any other world, on a server and on the title screen. */
    public static Kind current(Minecraft minecraft) {
        MinecraftServer server = minecraft.level == null ? null : minecraft.getSingleplayerServer();
        if (server == null) {
            return null;
        }
        if (server != known) {
            known = server;
            knownKind = kindOf(root(server));
        }
        return knownKind;
    }

    private static Kind kindOf(Path world) {
        String said = read(world).getProperty(KIND);
        for (Kind kind : Kind.values()) {
            if (kind.name().equals(said)) {
                return kind;
            }
        }
        return null;
    }

    private static Path folder(Minecraft minecraft, String name) {
        return minecraft.getLevelSource().getLevelPath(name);
    }

    private static Path root(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
    }

    private static Path file(Path world) {
        return world.resolve("radiante").resolve("test_world.properties");
    }

    private static Properties read(Path world) {
        Properties said = new Properties();
        Path file = file(world);
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                said.load(reader);
            } catch (IOException | IllegalArgumentException e) {
                RadianteClient.LOGGER.warn("{} could not be read", file, e);
            }
        }
        return said;
    }

    private static boolean write(Path world, Properties said) {
        Path file = file(world);
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file)) {
                said.store(writer, "Made by Radiante's settings, Debug section. Without this file it is a world like any other.");
            }
            return true;
        } catch (IOException e) {
            RadianteClient.LOGGER.warn("{} could not be written; nothing is built in this world", file, e);
            return false;
        }
    }
}
