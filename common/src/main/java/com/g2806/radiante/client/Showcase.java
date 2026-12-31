package com.g2806.radiante.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * {@code /radiante showcase}: builds a gallery of small rooms, each exercising one part of the renderer (glass, light
 * sources, water, foliage, entities, text...), so a new Minecraft version or a renderer change can be checked by
 * walking one corridor instead of hunting for each case in a world. Singleplayer only: the rooms are built by running
 * ordinary commands on the integrated server.
 *
 * <p>The gallery runs east from where the player stands: a walkway with seven rooms on each side. Every room is
 * 9 x 9 with a sign at its entrance saying what to look at. The ground it is built on is kept and comes back when the
 * gallery is cleared ({@link ShowcaseGround}).
 */
public final class Showcase {

    /** The kinds of gallery, as their files say. */
    private static final String ROOMS = "rooms";
    static final String BLOCKS = "blocks";
    private static final int ROOMS_PER_SIDE = 7;
    private static final int PITCH = 11;
    private static final int FIRST = 4;

    private static final String FLOOR = "smooth_stone";
    private static final String WALK = "polished_blackstone";
    private static final String TRIM = "quartz_block";
    private static final String WALL = "light_gray_concrete";

    private Showcase() {
    }

    /** Handles a {@code radiante ...} command typed by the player; true when it was one of ours. */
    public static boolean handle(String command) {
        String[] parts = command.trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (parts.length == 0 || !parts[0].equals("radiante")) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (parts.length >= 2 && parts[1].equals("biome")) {
            MinecraftServer server = minecraft.getSingleplayerServer();
            if (server == null || minecraft.player == null) {
                say(minecraft, "message.radiante.showcase.singleplayer");
                return true;
            }
            if (!commandsAllowed(server)) {
                say(minecraft, "message.radiante.showcase.cheats");
                return true;
            }
            BiomeTour.handle(minecraft, server, java.util.Arrays.copyOfRange(parts, 2, parts.length));
            return true;
        }
        if (parts.length < 2 || !parts[1].equals("showcase")) {
            say(minecraft, "message.radiante.showcase.usage");
            return true;
        }
        MinecraftServer server = minecraft.getSingleplayerServer();
        if (server == null || minecraft.player == null) {
            say(minecraft, "message.radiante.showcase.singleplayer");
            return true;
        }
        if (!commandsAllowed(server)) {
            say(minecraft, "message.radiante.showcase.cheats");
            return true;
        }
        String action = parts.length > 2 ? parts[2] : "build";
        BlockPos playerPos = minecraft.player.blockPosition();
        UUID player = minecraft.player.getUUID();
        float yaw = minecraft.player.getYRot();
        var dimension = minecraft.player.level().dimension();
        // Read here: the creative tabs the blocks are grouped by are the client's.
        var categories = action.equals("blocks") ? BlockGallery.collect(minecraft) : null;
        server.execute(() -> {
            ServerLevel level = server.getLevel(dimension);
            if (level == null) {
                return;
            }
            String reply;
            try {
                reply = categories == null ? perform(server, level, action, playerPos, yaw, player)
                    : build(server, level, BLOCKS, playerPos, BlockGallery.box(playerPos, categories),
                        () -> BlockGallery.build(level, playerPos, categories));
            } catch (RuntimeException e) {
                RadianteClient.LOGGER.error("/radiante showcase {} failed", action, e);
                reply = "message.radiante.showcase.failed";
            }
            String key = reply;
            if (key != null) {
                minecraft.execute(() -> say(minecraft, key));
            }
        });
        return true;
    }

    /**
     * The gallery and the biome tour run fill, setblock and tp with the server's own permission, so they are only
     * for a world whose owner allowed commands: in a survival world without them they would be a way around that
     * choice, and the gallery clears the ground it is built on. A development script runs in its own test worlds.
     */
    private static boolean commandsAllowed(MinecraftServer server) {
        return server.getWorldData().isAllowCommands() || System.getenv("RADIANTE_DEV_SCRIPT") != null
            || System.getenv("RADIANTE_DEV_PRESCRIPT") != null;
    }

    /** Runs on the server thread; returns the message to show the player, if any. */
    private static String perform(MinecraftServer server, ServerLevel level, String action, BlockPos playerPos,
        float yaw, UUID player) {
        if (action.equals("build")) {
            Builder builder = new Builder(playerPos);
            return build(server, level, ROOMS, playerPos, builder.box(), builder::build);
        }
        if (action.equals("clear")) {
            ShowcaseGround.Site site = nearest(level, playerPos, null);
            if (site == null) {
                return "message.radiante.showcase.none";
            }
            ShowcaseGround.loaded(level, site.box().inflatedBy(1), () -> ShowcaseGround.giveBack(level, site));
            if (site.box().inflatedBy(1).isInside(playerPos)) {
                // Where the gallery was asked for, someone could stand. Here there may be a hill again.
                teleport(server, level, player, site.origin(), 90);
            }
            return "message.radiante.showcase.cleared";
        }
        ShowcaseGround.Site site = nearest(level, playerPos, ROOMS);
        int room = room(action, site, playerPos, yaw);
        if (room == 0) {
            return "message.radiante.showcase.usage";
        }
        if (site == null) {
            return "message.radiante.showcase.none";
        }
        // 1-7 are on the north side of the walkway, 8-14 on the south side.
        int index = (room - 1) % ROOMS_PER_SIDE;
        teleport(server, level, player, site.origin().offset(FIRST + index * PITCH + 4, 0, 0),
            room > ROOMS_PER_SIDE ? 0 : 180);
        return null;
    }

    /** The room an action names: its number, or the one after or before the room the player is at. 0 for neither. */
    private static int room(String action, ShowcaseGround.Site site, BlockPos playerPos, float yaw) {
        int rooms = ROOMS_PER_SIDE * 2;
        if (action.equals("next") || action.equals("back")) {
            if (site == null) {
                return 1;
            }
            int index = Math.floorDiv(playerPos.getX() - site.origin().getX() - FIRST + 1, PITCH);
            if (index < 0) {
                return action.equals("next") ? 1 : rooms;
            }
            // In a room the place says which side it is; on the walkway between two, the way the player looks.
            int across = playerPos.getZ() - site.origin().getZ();
            boolean south = Math.abs(across) > 3 ? across > 0 : Math.cos(Math.toRadians(yaw)) > 0;
            int now = Math.min(index, ROOMS_PER_SIDE - 1) + (south ? ROOMS_PER_SIDE : 0);
            return Math.floorMod(now + (action.equals("next") ? 1 : -1), rooms) + 1;
        }
        try {
            int number = Integer.parseInt(action);
            return number >= 1 && number <= rooms ? number : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Builds a gallery: the galleries in its way are taken away first, the ground is kept, and once the commands ran
     * everything is joined up and checked.
     */
    private static String build(MinecraftServer server, ServerLevel level, String kind, BlockPos origin,
        BoundingBox wanted, Supplier<List<String>> commands) {
        String[] reply = {kind.equals(BLOCKS) ? "message.radiante.showcase.blocks" : "message.radiante.showcase.built"};
        for (ShowcaseGround.Site site : ShowcaseGround.sites(level)) {
            if (site.box().inflatedBy(1).intersects(wanted.inflatedBy(1))) {
                ShowcaseGround.loaded(level, site.box().inflatedBy(1), () -> ShowcaseGround.giveBack(level, site));
            }
        }
        ShowcaseGround.loaded(level, wanted.inflatedBy(1), () -> {
            BoundingBox box = ShowcaseGround.upToTheTop(level, wanted);
            if (!ShowcaseGround.take(level, kind, origin, box)) {
                reply[0] = "message.radiante.showcase.failed";
                return;
            }
            run(server, level, commands.get());
            List<String> loose = ShowcaseGround.settle(level, box);
            RadianteClient.LOGGER.info("[showcase] {} built, {} blocks with nothing to hold on to{}", kind, loose.size(),
                loose.isEmpty() ? "" : ": " + String.join(", ", loose));
        });
        return reply[0];
    }

    /** The gallery nearest to the player, of a kind or of any. Its file is in the world, so an earlier session's too. */
    private static ShowcaseGround.Site nearest(ServerLevel level, BlockPos near, String kind) {
        return ShowcaseGround.sites(level).stream().filter(site -> kind == null || site.kind().equals(kind))
            .min(Comparator.comparingDouble(site -> site.origin().distSqr(near))).orElse(null);
    }

    private static void teleport(MinecraftServer server, ServerLevel level, UUID player, BlockPos to, int yaw) {
        run(server, level, List.of(String.format(Locale.ROOT, "tp %s %d %d %d %d 0", player, to.getX(), to.getY(),
            to.getZ(), yaw)));
    }

    private static void say(Minecraft minecraft, String key) {
        if (minecraft.player != null) {
            minecraft.player.sendSystemMessage(Component.translatable(key));
        }
    }

    private static void run(MinecraftServer server, ServerLevel level, List<String> commands) {
        CommandSourceStack source = server.createCommandSourceStack().withLevel(level);
        // The output of hundreds of fills would bury the chat; a development run keeps it for checking.
        if (System.getenv("RADIANTE_DEV_SCRIPT") == null) {
            source = source.withSuppressedOutput();
        }
        for (String command : commands) {
            server.getCommands().performPrefixedCommand(source, command);
        }
    }

    /** Collects the commands of the gallery; coordinates are absolute, from the player's position at build time. */
    private static final class Builder {

        private final int ox;
        private final int oy;
        private final int oz;
        private final List<String> out = new ArrayList<>();
        // The room being built: its west edge, and which side of the walkway it is on.
        private int bx;
        private boolean south;

        Builder(BlockPos origin) {
            this.ox = origin.getX();
            this.oy = origin.getY();
            this.oz = origin.getZ();
        }

        private int length() {
            return FIRST + ROOMS_PER_SIDE * PITCH;
        }

        /** All the gallery covers: from the bottom of the pool to the air over the tower. */
        BoundingBox box() {
            return new BoundingBox(this.ox - 2, this.oy - 4, this.oz - 14, this.ox + length() + 1, this.oy + 10,
                this.oz + 14);
        }

        List<String> build() {
            // Ground and walkway.
            for (int x = this.ox - 2; x <= this.ox + length() + 1; x += 16) {
                int x2 = Math.min(x + 15, this.ox + length() + 1);
                cmd("fill %d %d %d %d %d %d %s strict", x, this.oy - 1, this.oz - 14, x2, this.oy - 1, this.oz + 14, FLOOR);
                cmd("fill %d %d %d %d %d %d %s strict", x, this.oy - 1, this.oz - 3, x2, this.oy - 1, this.oz + 3, WALK);
                cmd("fill %d %d %d %d %d %d %s strict", x, this.oy - 1, this.oz - 3, x2, this.oy - 1, this.oz - 3, TRIM);
                cmd("fill %d %d %d %d %d %d %s strict", x, this.oy - 1, this.oz + 3, x2, this.oy - 1, this.oz + 3, TRIM);
            }

            room(0, false, WALL, false, "Glass", "Clear, stained,", "tinted, panes.", "Look both ways");
            glass();
            room(0, true, WALL, false, "Light blocks", "Each one lights", "what is round", "it: its colour");
            lightBlocks();
            room(1, false, "black_concrete", true, "Dark room", "Coloured lights,", "pillar shadows.", "Does it settle?");
            darkRoom();
            room(1, true, WALL, false, "Water", "Depth, caustics,", "reflections,", "waterfall, kelp");
            water();
            room(2, false, "deepslate_bricks", false, "Lava and fire", "Glow on walls,", "fire, campfires,", "magma");
            lava();
            room(2, true, WALL, false, "Foliage", "Leaves, plants,", "cobweb, bars:", "clean edges?");
            foliage();
            room(3, false, WALL, false, "Translucent", "Slime, honey,", "ice, a rainbow,", "Nether portal");
            translucent();
            room(3, true, WALL, false, "Entities", "Mobs, armour,", "fur and wool:", "their shadows");
            entities();
            room(4, false, "black_concrete", true, "Entity lights", "Glowing items,", "end crystal,", "item frames");
            entityLights();
            room(4, true, WALL, false, "Block entities", "Chest, bed, bell,", "signs, skull,", "End portal");
            blockEntities();
            room(5, false, WALL, false, "Shapes", "Stairs, slabs,", "fences, walls:", "sun shadows");
            shapes();
            room(5, true, WALL, false, "Materials", "Metals, gems,", "polished stone.", "PBR shows here");
            materials();
            room(6, false, WALL, false, "Smoke and rain", "Campfire smoke.", "/weather rain", "for wet ground");
            particles();
            room(6, true, WALL, false, "Sky and fog", "Climb the tower.", "/time set noon", "or midnight");
            vista();
            return this.out;
        }

        private void cmd(String format, Object... args) {
            this.out.add(String.format(Locale.ROOT, format, args));
        }

        // ---- room coordinates: lx 0-8 west to east, ly 0 is the first air level, lz 0 (walkway side) to 8 (back) ----

        private int x(int lx) {
            return this.bx + lx;
        }

        private int y(int ly) {
            return this.oy + ly;
        }

        private int z(int lz) {
            return this.south ? this.oz + 4 + lz : this.oz - 4 - lz;
        }

        private void set(int lx, int ly, int lz, String block) {
            cmd("setblock %d %d %d %s strict", x(lx), y(ly), z(lz), block);
        }

        private void fill(int lx1, int ly1, int lz1, int lx2, int ly2, int lz2, String block) {
            cmd("fill %d %d %d %d %d %d %s strict", x(lx1), y(ly1), z(lz1), x(lx2), y(ly2), z(lz2), block);
        }

        private void summon(String entity, double lx, double ly, double lz, String nbt) {
            double wz = this.south ? this.oz + 4 + lz + 0.5 : this.oz - 4 - lz + 0.5;
            String tagged = nbt.isEmpty() ? "{Tags:[\"" + ShowcaseGround.TAG + "\"]}"
                : "{Tags:[\"" + ShowcaseGround.TAG + "\"]," + nbt.substring(1);
            cmd("summon %s %.2f %.2f %.2f %s", entity, this.bx + lx + 0.5, (double) this.oy + ly, wz, tagged);
        }

        /** Which way a block in this room faces to look at the walkway. */
        private String front() {
            return this.south ? "north" : "south";
        }

        /** The shell of a room: floor, three walls, an optional roof, a trim line and its sign on the walkway. */
        private void room(int index, boolean southSide, String wall, boolean roofed, String title, String... lines) {
            this.bx = this.ox + FIRST + index * PITCH;
            this.south = southSide;
            fill(-1, 0, 9, 9, 4, 9, wall);
            fill(-1, 0, 0, -1, 4, 9, wall);
            fill(9, 0, 0, 9, 4, 9, wall);
            fill(-1, 5, 0, 9, 5, 9, TRIM);
            if (roofed) {
                fill(0, 5, 0, 8, 5, 8, wall);
                // A front wall with a doorway keeps the room dark.
                fill(-1, 0, 0, 9, 4, 0, wall);
                fill(3, 0, 0, 5, 2, 0, "air");
                fill(0, -1, 0, 8, -1, 8, "polished_deepslate");
            } else {
                fill(0, 5, 0, 8, 5, 8, "air");
            }
            // Beside the entrance, turned to whoever stands in the middle of the walkway: the way in and the view stay free.
            int signZ = this.south ? this.oz + 2 : this.oz - 2;
            cmd("setblock %d %d %d %s strict", x(0), this.oy, signZ, "quartz_pillar");
            cmd("setblock %d %d %d oak_sign[rotation=%d]{front_text:{messages:[\"%s\",\"%s\",\"%s\",\"%s\"]}} strict",
                x(0), this.oy + 1, signZ, this.south ? 10 : 14, (index + 1 + (southSide ? ROOMS_PER_SIDE : 0)) + ". " + title,
                lines[0], lines[1], lines[2]);
        }

        private void glass() {
            String[] colours = {"white", "red", "orange", "yellow", "lime", "cyan", "blue", "purple", "black"};
            // Back row: a coloured wall with lights, seen through each kind of glass in front of it.
            for (int i = 0; i < 9; i++) {
                set(i, 0, 8, colours[i] + "_concrete");
                set(i, 1, 8, colours[i] + "_concrete");
                set(i, 2, 8, "sea_lantern");
            }
            fill(0, 0, 6, 2, 2, 6, "glass");
            for (int i = 3; i < 6; i++) {
                fill(i, 0, 6, i, 2, 6, colours[i - 2] + "_stained_glass");
            }
            fill(6, 0, 6, 8, 2, 6, "tinted_glass");
            fill(0, 0, 3, 3, 2, 3, "glass_pane");
            fill(5, 0, 3, 8, 2, 3, "light_blue_stained_glass_pane");
            // A glass box to look into and out of.
            fill(3, 0, 1, 5, 2, 1, "glass");
            set(4, 0, 1, "air");
        }

        private void lightBlocks() {
            String[] lights = {"torch", "lantern", "soul_lantern", "glowstone", "sea_lantern", "shroomlight",
                "redstone_lamp[lit=true]", "ochre_froglight", "verdant_froglight", "pearlescent_froglight",
                "end_rod", "jack_o_lantern[facing=" + front() + "]", "magma_block", "crying_obsidian",
                "copper_bulb[lit=true]", "soul_torch", "candle[candles=4,lit=true]", "amethyst_cluster",
                "copper_torch", "copper_lantern", "waxed_oxidized_copper_bulb[lit=true]", "redstone_torch",
                "respawn_anchor[charges=4]", "lava_cauldron", "enchanting_table", "ender_chest[facing=" + front() + "]",
                "brewing_stand"};
            for (int i = 0; i < lights.length; i++) {
                int lx = i % 9;
                // Three rows, each a step higher than the one before it, to be seen over it.
                int row = i / 9;
                int lz = 2 + row * 2;
                fill(lx, 0, lz, lx, row, lz, "polished_andesite");
                if (lights[i].startsWith("redstone_lamp")) {
                    // It stays lit over a block of redstone; over any other it goes out at the first change beside it.
                    set(lx, row, lz, "redstone_block");
                }
                set(lx, row + 1, lz, lights[i]);
            }
            fill(0, 0, 8, 8, 4, 8, "white_concrete");
        }

        private void darkRoom() {
            set(1, 0, 7, "ochre_froglight");
            set(7, 0, 7, "verdant_froglight");
            set(4, 3, 4, "pearlescent_froglight");
            set(1, -1, 2, "redstone_block");
            set(1, 0, 2, "redstone_lamp[lit=true]");
            fill(7, 0, 2, 7, 1, 2, "quartz_pillar");
            set(7, 2, 2, "soul_lantern");
            for (int[] p : new int[][] {{3, 5}, {5, 5}, {3, 3}, {5, 3}}) {
                fill(p[0], 0, p[1], p[0], 2, p[1], "quartz_pillar");
            }
            fill(0, 0, 8, 8, 0, 8, "smooth_quartz_slab");
        }

        private void water() {
            fill(0, -4, 1, 8, -1, 8, "prismarine_bricks");
            fill(1, -3, 2, 7, -1, 7, "water");
            set(2, -3, 3, "sea_pickle[pickles=4,waterlogged=true]");
            set(6, -3, 6, "sea_lantern");
            fill(3, -3, 5, 3, -2, 5, "kelp_plant");
            set(3, -1, 5, "kelp");
            set(5, -3, 3, "seagrass");
            set(5, 0, 5, "lily_pad");
            // A waterfall down the back wall. A block on each side of the spring sends all of it forward, into the pool:
            // it would spread along the wall otherwise, and over the rim to the walkway.
            fill(3, 0, 8, 5, 4, 8, "stone_bricks");
            set(4, 4, 8, "water");
            fill(0, -1, 0, 8, -1, 0, "smooth_stone");
        }

        private void lava() {
            fill(1, -2, 5, 4, -1, 8, "deepslate_bricks");
            fill(2, -1, 6, 3, -1, 7, "lava");
            fill(6, -1, 5, 7, -1, 6, "netherrack");
            fill(6, 0, 5, 7, 0, 6, "fire");
            set(2, 0, 2, "campfire");
            set(6, 0, 2, "soul_campfire");
            fill(4, -1, 2, 4, -1, 3, "magma_block");
            set(7, -1, 8, "soul_sand");
            set(7, 0, 8, "soul_fire");
        }

        private void foliage() {
            fill(0, -1, 0, 8, -1, 8, "grass_block");
            String[] leaves = {"oak", "birch", "spruce", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "azalea"};
            for (int i = 0; i < 9; i++) {
                fill(i, 0, 8, i, 1, 8, leaves[i] + "_leaves[persistent=true]");
            }
            String[] plants = {"short_grass", "fern", "dandelion", "poppy", "blue_orchid", "allium", "oxeye_daisy",
                "cornflower", "dead_bush"};
            for (int i = 0; i < 9; i++) {
                set(i, 0, 6, plants[i]);
            }
            set(1, 0, 4, "tall_grass[half=lower]");
            set(1, 1, 4, "tall_grass[half=upper]");
            set(3, 0, 4, "sunflower[half=lower]");
            set(3, 1, 4, "sunflower[half=upper]");
            fill(5, 0, 4, 5, 2, 4, "bamboo");
            set(7, 0, 4, "sweet_berry_bush[age=3]");
            fill(0, 0, 2, 2, 1, 2, "cobweb");
            fill(4, 0, 2, 5, 1, 2, "iron_bars");
            fill(7, 0, 2, 8, 1, 2, "oak_fence");
            fill(0, 2, 8, 8, 2, 8, "oak_log");
            fill(0, 2, 7, 8, 2, 7, "vine[south=true]");
        }

        private void translucent() {
            set(1, 0, 6, "slime_block");
            set(3, 0, 6, "honey_block");
            set(5, 0, 6, "ice");
            set(7, 0, 6, "packed_ice");
            set(5, 1, 6, "blue_ice");
            String[] rainbow = {"red", "orange", "yellow", "lime", "light_blue", "blue", "purple"};
            for (int i = 0; i < rainbow.length; i++) {
                fill(1 + i, 0, 3, 1 + i, 2, 3, rainbow[i] + "_stained_glass");
            }
            // A lit nether portal at the back.
            fill(2, 0, 8, 6, 4, 8, "obsidian");
            fill(3, 1, 8, 5, 3, 8, "nether_portal[axis=x]");
        }

        private void entities() {
            fill(0, -1, 0, 8, -1, 8, "grass_block");
            String still = "{NoAI:1b,PersistenceRequired:1b,Silent:1b,Invulnerable:1b}";
            summon("cow", 1, 0, 6, still);
            summon("sheep", 3, 0, 6, still);
            summon("villager", 5, 0, 6, still);
            summon("iron_golem", 7, 0, 6, still);
            summon("creeper", 1, 0, 3, "{NoAI:1b,PersistenceRequired:1b,Silent:1b,Invulnerable:1b,powered:1b}");
            summon("husk", 3, 0, 3, still);
            summon("enderman", 5, 0, 3, still);
            summon("armor_stand", 7, 0, 3, "{ShowArms:1b,Invulnerable:1b,equipment:{head:{id:\"minecraft:diamond_helmet\"},"
                + "chest:{id:\"minecraft:golden_chestplate\"},legs:{id:\"minecraft:iron_leggings\"},"
                + "feet:{id:\"minecraft:netherite_boots\"},mainhand:{id:\"minecraft:diamond_sword\"}}}");
            summon("allay", 4, 2, 5, still);
        }

        private void entityLights() {
            String lasting = "Age:-32768,PickupDelay:32767";
            summon("item", 2, 0, 6, "{" + lasting + ",Item:{id:\"minecraft:glowstone\",count:1}}");
            summon("item", 4, 0, 6, "{" + lasting + ",Item:{id:\"minecraft:torch\",count:1}}");
            summon("item", 6, 0, 6, "{" + lasting + ",Item:{id:\"minecraft:sea_lantern\",count:1}}");
            summon("item", 2, 0, 3, "{" + lasting + ",Item:{id:\"minecraft:lava_bucket\",count:1}}");
            summon("item", 6, 0, 3, "{" + lasting + ",Item:{id:\"minecraft:redstone_torch\",count:1}}");
            set(4, 0, 4, "bedrock");
            summon("end_crystal", 4, 1, 4, "{ShowBottom:0b}");
            fill(0, 0, 8, 8, 3, 8, "smooth_quartz");
            frame("glow_item_frame", 1, "shroomlight");
            frame("item_frame", 7, "glowstone");
        }

        /** A frame on the back wall. It wants to be told where it stands and what it hangs at, or it is refused. */
        private void frame(String entity, int lx, String item) {
            cmd("summon %1$s %2$d %3$d %4$d {Pos:[%2$d.5d,%3$d.5d,%4$d.5d],block_pos:[I;%2$d,%3$d,%4$d],"
                + "Tags:[\"%5$s\"],Facing:%6$d,Item:{id:\"minecraft:%7$s\",count:1}}", entity, x(lx), y(1), z(7),
                ShowcaseGround.TAG, this.south ? 2 : 3, item);
        }

        private void blockEntities() {
            String f = front();
            set(0, 0, 7, "chest[facing=" + f + "]");
            // A bed lying along the west wall, its head towards the back.
            set(0, 0, 5, "red_bed[part=head,facing=" + (this.south ? "south" : "north") + "]");
            set(0, 0, 4, "red_bed[part=foot,facing=" + (this.south ? "south" : "north") + "]");
            set(1, 0, 7, "ender_chest[facing=" + f + "]");
            set(2, 0, 7, "shulker_box");
            set(3, 0, 7, "enchanting_table");
            set(4, 0, 7, "lectern[facing=" + f + "]");
            set(5, 0, 7, "bell[attachment=floor,facing=" + f + "]");
            set(6, 0, 7, "skeleton_skull[rotation=" + (this.south ? 8 : 0) + "]");
            set(7, 0, 7, "decorated_pot");
            set(8, 0, 7, "red_banner[rotation=" + (this.south ? 8 : 0) + "]");
            cmd("setblock %d %d %d oak_sign[rotation=%d]{front_text:{has_glowing_text:1b,color:\"yellow\","
                + "messages:[\"Glowing text\",\"0123456789\",\"AaBbCc\",\"\"]}} strict", x(1), y(0), z(4), this.south ? 8 : 0);
            cmd("setblock %d %d %d birch_sign[rotation=%d]{front_text:{messages:[\"Plain text\",\"0123456789\","
                + "\"AaBbCc\",\"\"]}} strict", x(3), y(0), z(4), this.south ? 8 : 0);
            // End portal and gateway blocks, framed.
            fill(5, -1, 3, 7, -1, 5, "end_stone_bricks");
            // Behind glass, or a step into the room ends in the End.
            set(6, -1, 4, "end_portal");
            set(6, 0, 4, "glass");
            set(8, 0, 3, "end_stone_bricks");
            set(7, 1, 3, "glass");
            fill(8, 1, 2, 8, 1, 4, "glass");
            set(8, 1, 3, "end_gateway");
            set(8, 2, 3, "glass");
            // A beacon with its beam.
            fill(0, -2, 0, 2, -2, 2, "iron_block");
            set(1, -1, 1, "beacon");
        }

        private void shapes() {
            String f = front();
            for (int i = 0; i < 5; i++) {
                fill(i, 0, 8 - i, i, i, 8 - i, "stone_bricks");
                set(i, i + 1, 8 - i, "stone_brick_stairs[facing=east]");
            }
            fill(6, 0, 7, 8, 0, 7, "stone_brick_slab");
            fill(6, 1, 8, 8, 1, 8, "stone_brick_slab[type=top]");
            fill(6, 0, 4, 8, 0, 4, "cobblestone_wall");
            fill(6, 0, 2, 8, 0, 2, "oak_fence");
            set(7, 1, 2, "oak_fence_gate[facing=" + f + "]");
            set(1, 0, 2, "oak_trapdoor[half=top]");
            set(2, 0, 2, "anvil");
            set(3, 0, 2, "hopper");
            set(4, 0, 2, "lightning_rod");
            fill(0, 0, 5, 0, 3, 5, "iron_chain");
            set(2, 0, 5, "scaffolding");
            set(4, 0, 5, "pointed_dripstone");
        }

        private void materials() {
            String[] blocks = {"iron_block", "gold_block", "copper_block", "diamond_block", "emerald_block",
                "netherite_block", "lapis_block", "redstone_block", "amethyst_block", "polished_granite",
                "polished_diorite", "polished_andesite", "polished_deepslate", "smooth_basalt", "obsidian",
                "quartz_block", "bricks", "oak_planks", "sandstone", "terracotta", "white_wool", "moss_block",
                "snow_block", "mud_bricks", "exposed_copper", "weathered_copper", "oxidized_copper"};
            for (int i = 0; i < blocks.length; i++) {
                set(i % 9, i / 9, 8, blocks[i]);
            }
            // Polished floor strips, for reflections with a PBR pack.
            fill(0, -1, 2, 8, -1, 3, "polished_blackstone");
            fill(0, -1, 5, 8, -1, 6, "smooth_quartz");
            set(4, 0, 5, "sea_lantern");
        }

        private void particles() {
            fill(0, -1, 0, 8, -1, 8, "stone");
            for (int i = 1; i < 8; i += 2) {
                set(i, -1, 6, "hay_block");
                set(i, 0, 6, "campfire");
            }
            set(2, 0, 2, "soul_campfire[signal_fire=true]");
            set(6, 0, 2, "torch");
            set(4, 0, 3, "cauldron");
        }

        private void vista() {
            // A tower with a ladder to look out over the gallery and the horizon.
            fill(3, 0, 3, 5, 7, 5, "stone_bricks");
            fill(4, 0, 4, 4, 8, 4, "air");
            fill(4, 0, 4, 4, 7, 4, "ladder[facing=" + front() + "]");
            fill(4, 0, 3, 4, 1, 3, "air");
            fill(4, 0, 5, 4, 7, 5, "stone_bricks");
            fill(2, 7, 2, 6, 7, 6, "smooth_stone_slab[type=top]");
            set(4, 7, 4, "air");
            fill(2, 8, 2, 6, 8, 6, "air");
            for (int[] p : new int[][] {{2, 2}, {6, 2}, {2, 6}, {6, 6}}) {
                set(p[0], 8, p[1], "lantern");
            }
        }
    }
}
