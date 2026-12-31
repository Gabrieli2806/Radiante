package com.g2806.radiante.client;

import com.g2806.radiante.compat.VersionCompat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * Scripted test runs for development, driven entirely by the {@code RADIANTE_DEV_SCRIPT} environment variable and
 * inert without it. The script is a {@code ;}-separated list of {@code tick:action} steps counted from the moment
 * the player is in a world, where the action is {@code shot=name} (screenshot to {@code screenshots/name.png}),
 * {@code cmd=/command} (run a chat command), {@code break=x,y,z,stage} (show block cracks), {@code packs=a,b} or {@code packs=none} (set the
 * resource packs and reload), {@code reload} (reload resource packs), {@code fps} (log
 * the frame rate), {@code warmup} (start the title screen's shader warm-up now, whatever the stored fingerprint says) or {@code quit}.
 * For controller support: {@code key=up} (a key pressed on the open screen), {@code nav=down} (a focus move, the way
 * Controlify moves) and {@code pad=...} (a virtual gamepad through Controlify's SDL, see {@link DevGamepad}).
 */
public final class DevAutomation {

    private record Step(int tick, String action) {
    }

    private static final List<Step> STEPS = new ArrayList<>();
    /** Steps counted from the client's first tick, for everything that has to happen before a world is open. */
    private static final List<Step> PRE_STEPS = new ArrayList<>();
    private static int clientTicks = -1;
    private static int nextPre;
    private static int worldTicks = -1;
    /**
     * Whether the world script waits while its pipeline is built on the worker and the world is drawn without ray
     * tracing (PipelineCompile): a script's pictures and frame times are of the tracer, and with a cold driver cache
     * they were all taken of Minecraft's own picture. Off (holdforrt=false) for cold_start.py, which watches that
     * wait itself.
     */
    private static boolean holdForRayTracing = true;
    private static boolean holding;
    private static int next;
    private static boolean active;

    /** Whether a development script is driving the game, which must run as fast unfocused as focused. */
    public static boolean isScripted() {
        return active;
    }
    /** A test world is being opened: its experimental-settings backup prompt is answered here, not by a person. */
    private static boolean openingTestWorld;
    /** On the server connect= joined, one of this machine's own: a script runs there as in a test world. */
    private static boolean onTestServer;
    private static net.minecraft.client.gui.screens.Screen answeredBackup;
    private static final String TEST_WORLD_PREFIX = "Radiante";

    /**
     * A camera glide ({@code glide=} step): so many frames left, the step each frame takes (yaw and pitch in degrees,
     * then x, y, z in blocks), and the screenshot taken once it has stopped.
     */
    private static int glideFrames;
    /**
     * Frame times ({@code frames=} step): the time from one traced frame to the next, and the part of it spent in the
     * level's render on the render thread (Radiante's CPU work and any wait on the GPU there), so -1 when not
     * recording. Preallocated, so recording allocates nothing per frame.
     */
    private static final long[] FRAME_NS = new long[30000];
    private static final long[] LEVEL_NS = new long[30000];
    private static int recordedFrames = -1;
    private static long lastFrameNs;
    private static long levelStartNs;
    private static String recordingLabel = "";
    private static final double[] GLIDE_STEP = new double[5];
    private static String glideShot;
    private static String pendingHdrShot;
    // burst=<name>,<frames>,<switch frame>,<slot>: a screenshot of every frame drawn, the hotbar slot changed after one.
    private static String burstName;
    private static int burstFrames;
    private static int burstLeft;
    private static int burstSwitchFrame;
    private static int burstSlot;

    private DevAutomation() {
    }

    /**
     * Moves the camera one step of a glide, once a frame before the level is drawn. Steps per frame rather than per
     * tick give the smooth motion a denoiser's history sees from a mouse (a tick's step stands still for several
     * frames and then jumps) and end at a pose known in advance, so the frame drawn as the glide ends (frameDrawn) can
     * be compared with a still, converged one from there. That frame shows the pose one step short of the last: the
     * camera of a frame is placed before this runs.
     */
    public static void frame() {
        if (recordedFrames >= 0) {
            levelStartNs = System.nanoTime();
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!active || minecraft.player == null || glideFrames == 0) {
            return;
        }
        var player = minecraft.player;
        float yaw = player.getYRot() + (float) GLIDE_STEP[0];
        float pitch = Math.clamp(player.getXRot() + (float) GLIDE_STEP[1], -90.0F, 90.0F);
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
        double x = player.getX() + GLIDE_STEP[2];
        double y = player.getY() + GLIDE_STEP[3];
        double z = player.getZ() + GLIDE_STEP[4];
        player.setPos(x, y, z);
        player.xo = x;
        player.yo = y;
        player.zo = z;
        player.xOld = x;
        player.yOld = y;
        player.zOld = z;
        glideFrames--;
    }

    private static void logFrameTimes(Minecraft minecraft) {
        int n = recordedFrames;
        if (n < 10) {
            RadianteClient.LOGGER.info("[dev] frames {}: only {} frames", recordingLabel, n);
            return;
        }
        long[] frames = java.util.Arrays.copyOf(FRAME_NS, n);
        long[] level = java.util.Arrays.copyOf(LEVEL_NS, n);
        // The slowest frames in the order they came, each with its level render: whether a hitch was the renderer's
        // or happened outside it (a tick, chunk work on the render thread, a collection).
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        java.util.Arrays.sort(order, (a, b) -> Long.compare(frames[b], frames[a]));
        Integer[] slowest = java.util.Arrays.copyOf(order, Math.min(8, n));
        java.util.Arrays.sort(slowest);
        StringBuilder worst = new StringBuilder();
        for (int i : slowest) {
            worst.append(String.format(java.util.Locale.ROOT, " #%d %.1f/%.1f", i, frames[i] / 1e6, level[i] / 1e6));
        }
        long total = 0L;
        for (long t : frames) {
            total += t;
        }
        java.util.Arrays.sort(frames);
        java.util.Arrays.sort(level);
        long median = frames[n / 2];
        int worstCount = Math.max(1, n / 100);
        long worstTotal = 0L;
        for (int i = n - worstCount; i < n; i++) {
            worstTotal += frames[i];
        }
        int hitches = 0;
        for (long t : frames) {
            if (t > 2L * median) {
                hitches++;
            }
        }
        RadianteClient.LOGGER.info(String.format(java.util.Locale.ROOT,
            "[dev] frames %s: %d frames, avg %.1f fps (%.2f ms), 1%% low %.1f fps, p99 %.2f ms, max %.2f ms, "
                + "hitches %d, median %.2f ms, level render median %.2f ms p99 %.2f ms; gpu %s",
            recordingLabel, n, n * 1e9 / total, total / 1e6 / n, worstCount * 1e9 / worstTotal,
            frames[Math.min(n - 1, (int) (n * 0.99))] / 1e6, frames[n - 1] / 1e6, hitches, median / 1e6,
            level[n / 2] / 1e6, level[Math.min(n - 1, (int) (n * 0.99))] / 1e6,
            com.g2806.radiante.client.pipeline.Pipeline.gpuStats()));
        RadianteClient.LOGGER.info("[dev] frames {} slowest (frame/level ms):{}", recordingLabel, worst);
        int onScreen = com.g2806.radiante.client.render.FrameGeneration.presentedFrameRate();
        if (onScreen > 0) {
            RadianteClient.LOGGER.info("[dev] frames {} frame generation {}x: {} fps on screen", recordingLabel,
                com.g2806.radiante.client.render.FrameGeneration.multiplier(), onScreen);
        }
        float latency = com.g2806.radiante.client.render.FrameGeneration.reflexLatencyMs(0);
        if (latency > 0.0f) {
            // The driver's timings of the last frames it kept (up to 64), not of the whole recording.
            RadianteClient.LOGGER.info(String.format(java.util.Locale.ROOT,
                "[dev] frames %s reflex mode %d: pc latency %.2f ms (simulation %.2f, render submit %.2f, gpu %.2f)",
                recordingLabel, com.g2806.radiante.client.option.Options.reflexMode, latency,
                com.g2806.radiante.client.render.FrameGeneration.reflexLatencyMs(1),
                com.g2806.radiante.client.render.FrameGeneration.reflexLatencyMs(2),
                com.g2806.radiante.client.render.FrameGeneration.reflexLatencyMs(3)));
        }
        float toPresent = com.g2806.radiante.client.render.FrameGeneration.reflexLatencyMs(4);
        if (toPresent > 0.0f) {
            RadianteClient.LOGGER.info(String.format(java.util.Locale.ROOT,
                "[dev] frames %s: %.2f ms from the simulation's start to the rendered frame's present", recordingLabel,
                toPresent));
        }
    }

    /** Takes a glide's screenshot once the frame drawn at its last step is in the target. */
    public static void frameDrawn() {
        if (!active) {
            return;
        }
        if (recordedFrames >= 0 && recordedFrames < FRAME_NS.length) {
            long now = System.nanoTime();
            if (lastFrameNs != 0L) {
                FRAME_NS[recordedFrames] = now - lastFrameNs;
                LEVEL_NS[recordedFrames] = now - levelStartNs;
                recordedFrames++;
            }
            lastFrameNs = now;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (pendingHdrShot != null && glideFrames == 0) {
            String shotName = pendingHdrShot;
            pendingHdrShot = null;
            captureHdrPreview(minecraft, shotName);
        }
        if (burstLeft > 0) {
            int index = burstFrames - burstLeft;
            String name = String.format("%s_%02d.png", burstName, index);
            Screenshot.grab(minecraft.gameDirectory, name, minecraft.gameRenderer.mainRenderTarget(), 1,
                message -> RadianteClient.LOGGER.info("[dev] screenshot {}", name));
            if (index == burstSwitchFrame && minecraft.player != null) {
                minecraft.player.getInventory().setSelectedSlot(burstSlot);
                RadianteClient.LOGGER.info("[dev] burst slot {} after frame {}", burstSlot, index);
            }
            burstLeft--;
        }
        if (glideFrames != 0 || glideShot == null) {
            return;
        }
        String shot = glideShot;
        glideShot = null;
        if (shot.startsWith("hdr:")) {
            captureHdrPreview(minecraft, shot.substring(4));
            return;
        }
        String name = shot + ".png";
        Screenshot.grab(minecraft.gameDirectory, name, minecraft.gameRenderer.mainRenderTarget(), 1,
            message -> RadianteClient.LOGGER.info("[dev] screenshot {}", name));
    }

    private static void captureHdrPreview(Minecraft minecraft, String shotName) {
        // hdrshot=name.hdr keeps the light itself (dev/hdr_calibration.py), any other name a preview of it.
        java.nio.file.Path outPath = minecraft.gameDirectory.toPath().resolve("screenshots").resolve(
            shotName.endsWith(".hdr") ? shotName : shotName + ".png");
        try {
            java.nio.file.Files.createDirectories(outPath.getParent());
        } catch (java.io.IOException ignored) {
        }
        com.g2806.radiante.client.hdr.HdrDisplay.requestPreviewCapture(outPath.toAbsolutePath().toString());
    }

    public static void register() {
        if (System.getenv("RADIANTE_DEV_ADDON") != null || Boolean.getBoolean("radiante.devAddon")) {
            registerFakeAddon();
        }
        String preScript = System.getenv("RADIANTE_DEV_PRESCRIPT");
        if (preScript != null && !preScript.isBlank()) {
            for (String part : preScript.split(";")) {
                int colon = part.indexOf(':');
                if (colon > 0) {
                    PRE_STEPS.add(new Step(Integer.parseInt(part.substring(0, colon).trim()),
                        part.substring(colon + 1)));
                }
            }
            PRE_STEPS.sort((a, b) -> Integer.compare(a.tick(), b.tick()));
        }

        String script = System.getenv("RADIANTE_DEV_SCRIPT");
        if (script == null || script.isBlank()) {
            active = !PRE_STEPS.isEmpty();
            return;
        }
        // "@<file>": the script is that file's text, for one too long for an environment variable (a sweep of every
        // setting). Its steps may be on lines of their own.
        if (script.startsWith("@")) {
            try {
                script = java.nio.file.Files.readString(java.nio.file.Path.of(script.substring(1).trim()))
                    .replace("\r", "").replace("\n", ";");
            } catch (java.io.IOException e) {
                RadianteClient.LOGGER.error("[dev] the script file {} could not be read", script.substring(1), e);
                active = !PRE_STEPS.isEmpty();
                return;
            }
        }
        for (String part : script.split(";")) {
            int colon = part.indexOf(':');
            if (colon > 0) {
                STEPS.add(new Step(Integer.parseInt(part.substring(0, colon).trim()), part.substring(colon + 1)));
            }
        }
        STEPS.sort((a, b) -> Integer.compare(a.tick(), b.tick()));
        active = true;
        RadianteClient.LOGGER.info("[dev] script with {} steps", STEPS.size());
    }

    /**
     * Development: an addon with one option of each kind (RADIANTE_DEV_ADDON set, or -Dradiante.devAddon=true), to
     * see the Addons section without installing one. A second registration under the same id and a repeated key
     * check that mistakes are logged, not shown. Its values go to radiante/addons/radiante_dev_addon.properties. Its
     * icon is one named through the API (Radiante's own); the empty one names an icon that is not there, which is
     * logged once and leaves it without one.
     */
    private static void registerFakeAddon() {
        java.util.function.Function<String, net.minecraft.network.chat.Component> title =
            net.minecraft.network.chat.Component::literal;
        var addon = com.g2806.radiante.api.RadianteAddons.register("radiante_dev_addon", title.apply("Dev Addon"))
            .icon(net.minecraft.resources.Identifier.fromNamespaceAndPath("radiante", "icon.png"));
        addon.toggle("debug_rays", title.apply("Show debug rays"), title.apply("Draws the rays the addon casts."),
            false).onChange(value -> RadianteClient.LOGGER.info("[dev] addon debug_rays -> {}", value));
        addon.cycle("mode", title.apply("Mode"), title.apply("How the addon behaves."), List.of("calm", "normal",
            "wild"), "normal", value -> title.apply(value.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + value.substring(1)))
            .onChange(value -> {
                throw new IllegalStateException("dev addon listener failing on purpose: " + value);
            });
        addon.slider("range", title.apply("Range"), title.apply("How far the addon looks, in blocks."), 8, 64, 4, 16)
            .onChange(value -> RadianteClient.LOGGER.info("[dev] addon range -> {}", value));
        addon.toggle("debug_rays", title.apply("Duplicate"), null, true);
        com.g2806.radiante.api.RadianteAddons.register("radiante_dev_addon", title.apply("Duplicate addon"));
        com.g2806.radiante.api.RadianteAddons.register("radiante_dev_empty", title.apply("Empty Dev Addon"))
            .icon(net.minecraft.resources.Identifier.fromNamespaceAndPath("radiante", "textures/missing_icon.png"));
    }

    /** Opens a test world, creating it as a flat creative world first if needed; only names with the test prefix. */
    private static void openOrCreateTestWorld(Minecraft minecraft, String name) {
        if (!name.startsWith(TEST_WORLD_PREFIX)) {
            RadianteClient.LOGGER.warn("[dev] refusing test world {}: name must start with {}", name, TEST_WORLD_PREFIX);
            return;
        }
        openingTestWorld = true;
        if (minecraft.getLevelSource().levelExists(name)) {
            minecraft.createWorldOpenFlows().openWorld(name,
                () -> RadianteClient.LOGGER.info("[dev] opening test world {} failed", name));
            RadianteClient.LOGGER.info("[dev] open test world {}", name);
            return;
        }
        net.minecraft.world.level.LevelSettings settings = new net.minecraft.world.level.LevelSettings(name,
            net.minecraft.world.level.GameType.CREATIVE, net.minecraft.world.level.LevelSettings.DifficultySettings.DEFAULT,
            true, net.minecraft.world.level.WorldDataConfiguration.DEFAULT);
        minecraft.createWorldOpenFlows().createFreshLevel(name, settings,
            new net.minecraft.world.level.levelgen.WorldOptions(name.hashCode(), false, false),
            // "Terrain" in the name asks for real terrain (hills, trees, water) instead of a flat test world.
            name.contains("Terrain") ? net.minecraft.world.level.levelgen.presets.WorldPresets::createNormalWorldDimensions
                : net.minecraft.world.level.levelgen.presets.WorldPresets::createTestWorldDimensions,
            new net.minecraft.client.gui.screens.TitleScreen());
        RadianteClient.LOGGER.info("[dev] create test world {}", name);
    }

    private static void skipBackup(net.minecraft.client.gui.screens.BackupConfirmScreen screen) {
        try {
            java.lang.reflect.Field field =
                net.minecraft.client.gui.screens.BackupConfirmScreen.class.getDeclaredField("onProceed");
            field.setAccessible(true);
            ((net.minecraft.client.gui.screens.BackupConfirmScreen.Listener) field.get(screen)).proceed(false, false);
            RadianteClient.LOGGER.info("[dev] test world backup prompt skipped");
        } catch (ReflectiveOperationException e) {
            RadianteClient.LOGGER.warn("[dev] could not answer the backup prompt", e);
            openingTestWorld = false;
        }
    }

    private static boolean isTestWorld(Minecraft minecraft) {
        var server = minecraft.getSingleplayerServer();
        if (server == null) {
            return onTestServer;
        }
        // The save folder counts too: a copy of a player's world made for testing keeps the world's own name.
        String folder = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).normalize()
            .getFileName().toString();
        return server.getWorldData().getLevelName().startsWith(TEST_WORLD_PREFIX) || folder.startsWith(TEST_WORLD_PREFIX);
    }

    /** Called every client tick by RadianteClient; does nothing unless a script was given. */
    static void tick(Minecraft minecraft) {
        if (!active) {
            return;
        }
        lastTickNanos = System.nanoTime();
        if (stallWatcher == null) {
            startStallWatcher(Thread.currentThread());
        }
        clientTicks++;
        DevGamepad.tick();
        while (nextPre < PRE_STEPS.size() && PRE_STEPS.get(nextPre).tick() <= clientTicks) {
            run(minecraft, PRE_STEPS.get(nextPre++).action());
        }

        if (openingTestWorld
            && minecraft.gui.screen() instanceof net.minecraft.client.gui.screens.BackupConfirmScreen backup) {
            // Test worlds are flat worlds with experimental settings, so opening one asks for a backup first. The
            // answer is carried out a few ticks later and the prompt stays up meanwhile; answering it twice opened the
            // world twice, and the second server found the world's lock already taken.
            if (backup != answeredBackup) {
                answeredBackup = backup;
                skipBackup(backup);
            }
        }
        if (minecraft.player == null || minecraft.level == null) {
            // RADIANTE_DEV_LIVE_TITLE: orders are taken outside a world as well, to join a test server again after it restarts.
            if (System.getenv("RADIANTE_DEV_LIVE_TITLE") != null) {
                runLive(minecraft);
            }
            return;
        }
        openingTestWorld = false;
        if (worldTicks < 0 && !isTestWorld(minecraft)) {
            // Scripts teleport, fill and summon; run in a player's own world they would damage it.
            RadianteClient.LOGGER.warn("[dev] world is not a test world (name must start with {}); script stopped",
                TEST_WORLD_PREFIX);
            active = false;
            return;
        }
        boolean hold = holdForRayTracing && worldTicks >= 0
            && com.g2806.radiante.client.gui.PipelineCompile.handsWorldToVanilla();
        if (hold != holding) {
            holding = hold;
            RadianteClient.LOGGER.info(hold ? "[dev] script held while the pipeline is built"
                : "[dev] script resumed: ray tracing is back");
        }
        if (hold) {
            return;
        }
        worldTicks++;
        while (next < STEPS.size() && STEPS.get(next).tick() <= worldTicks) {
            run(minecraft, STEPS.get(next++).action());
        }
        runLive(minecraft);
    }

    // RADIANTE_DEV_LIVE=<file>: every line added to that file while the game runs is one more action, for work that
    // goes by what the last picture showed (finding a view), where a script would start the game over each time.
    private static final java.nio.file.Path LIVE_FILE = System.getenv("RADIANTE_DEV_LIVE") == null ? null
        : java.nio.file.Path.of(System.getenv("RADIANTE_DEV_LIVE"));
    private static int liveLines;

    private static void runLive(Minecraft minecraft) {
        if (LIVE_FILE == null) {
            return;
        }
        try {
            String text = java.nio.file.Files.readString(LIVE_FILE);
            // A line is whole once its end is written.
            List<String> lines = text.substring(0, text.lastIndexOf('\n') + 1).lines().toList();
            while (liveLines < lines.size()) {
                String action = lines.get(liveLines++).trim();
                if (!action.isEmpty()) {
                    run(minecraft, action);
                    RadianteClient.LOGGER.info("[dev] live {} done", liveLines);
                }
            }
        } catch (java.io.IOException | RuntimeException e) {
            RadianteClient.LOGGER.warn("[dev] live line {} failed", liveLines, e);
        }
    }

    private static void run(Minecraft minecraft, String action) {
        if (action.equals("f3")) {
            minecraft.debugEntries.setOverlayVisible(!minecraft.debugEntries.isOverlayVisible());
            return;
        }
        if (action.equals("screen=unsupported")) {
            minecraft.gui.setScreen(new com.g2806.radiante.client.gui.UnsupportedHardwareScreen(minecraft.gui.screen()));
            return;
        }
        if (action.equals("screen=creative")) {
            // The creative inventory: many item icons at once, for checking how the GUI draws items.
            minecraft.gui.setScreen(new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(
                minecraft.player, minecraft.level.enabledFeatures(), false));
            return;
        }
        if (action.equals("screen=packs")) {
            minecraft.gui.setScreen(new net.minecraft.client.gui.screens.packs.PackSelectionScreen(
                minecraft.getResourcePackRepository(), repository -> { }, minecraft.getResourcePackDirectory(),
                net.minecraft.network.chat.Component.translatable("resourcePack.title")));
            return;
        }
        if (action.startsWith("drop=")) {
            // A file dropped on the open screen, as from the desktop: the pack screen asks to copy it in.
            var screen = minecraft.gui.screen();
            if (screen != null) {
                screen.onFilesDrop(List.of(java.nio.file.Path.of(action.substring(5))));
            }
            RadianteClient.LOGGER.info("[dev] dropped {} on {}", action.substring(5),
                screen == null ? "no screen" : screen.getClass().getSimpleName());
            return;
        }
        if (action.equals("confirm")) {
            // Answers yes to the open confirmation screen (the pack screen's "copy these packs?").
            var screen = minecraft.gui.screen();
            if (screen instanceof net.minecraft.client.gui.screens.ConfirmScreen) {
                try {
                    java.lang.reflect.Field field =
                        net.minecraft.client.gui.screens.ConfirmScreen.class.getDeclaredField("callback");
                    field.setAccessible(true);
                    ((it.unimi.dsi.fastutil.booleans.BooleanConsumer) field.get(screen)).accept(true);
                    RadianteClient.LOGGER.info("[dev] confirmed");
                } catch (ReflectiveOperationException e) {
                    RadianteClient.LOGGER.warn("[dev] could not confirm", e);
                }
            } else {
                RadianteClient.LOGGER.info("[dev] nothing to confirm on {}",
                    screen == null ? "no screen" : screen.getClass().getSimpleName());
            }
            return;
        }
        if (action.startsWith("mouse=")) {
            // mouse=x,y: parks the cursor at window pixels, e.g. in a corner so no tooltip covers a screenshot.
            String[] xy = action.substring(6).split(",");
            try {
                for (String name : new String[] {"xpos", "ypos"}) {
                    java.lang.reflect.Field field = minecraft.mouseHandler.getClass().getDeclaredField(name);
                    field.setAccessible(true);
                    field.setDouble(minecraft.mouseHandler, Double.parseDouble(xy[name.equals("xpos") ? 0 : 1]));
                }
            } catch (ReflectiveOperationException e) {
                RadianteClient.LOGGER.warn("[dev] could not move the cursor", e);
            }
            return;
        }
        if (action.startsWith("litematic=")) {
            // litematic=x1,y1,z1,x2,y2,z2,ox,oy,oz: copies a box of the world into a Litematica schematic and
            // places it at another origin, for testing the schematic ghosts.
            String[] v = action.substring(10).split(",");
            int[] n = new int[9];
            for (int i = 0; i < 9; i++) {
                n[i] = Integer.parseInt(v[i]);
            }
            try {
                ClassLoader loader = DevAutomation.class.getClassLoader();
                Class<?> boxType = Class.forName("fi.dy.masa.litematica.selection.Box", true, loader);
                Class<?> areaType = Class.forName("fi.dy.masa.litematica.selection.AreaSelection", true, loader);
                Class<?> schematicType = Class.forName("fi.dy.masa.litematica.schematic.LitematicaSchematic", true, loader);
                Class<?> infoType = Class.forName(
                    "fi.dy.masa.litematica.schematic.LitematicaSchematic$SchematicSaveInfo", true, loader);
                Class<?> consumerType = Class.forName("fi.dy.masa.malilib.interfaces.IStringConsumer", true, loader);
                Class<?> placementType = Class.forName(
                    "fi.dy.masa.litematica.schematic.placement.SchematicPlacement", true, loader);
                Object box = boxType.getConstructor(net.minecraft.core.BlockPos.class, net.minecraft.core.BlockPos.class,
                    String.class).newInstance(new net.minecraft.core.BlockPos(n[0], n[1], n[2]),
                    new net.minecraft.core.BlockPos(n[3], n[4], n[5]), "main");
                Object area = areaType.getConstructor().newInstance();
                areaType.getMethod("addSubRegionBox", boxType, boolean.class).invoke(area, box, true);
                Object feedback = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[] {consumerType},
                    (proxy, method, arguments) -> null);
                Object schematic = schematicType.getMethod("createFromWorld", net.minecraft.world.level.Level.class,
                    areaType, infoType, String.class, consumerType).invoke(null, minecraft.level, area,
                    infoType.getConstructor(boolean.class, boolean.class).newInstance(false, false), "radiante",
                    feedback);
                Object placement = placementType.getMethod("createFor", schematicType,
                    net.minecraft.core.BlockPos.class, String.class, boolean.class, boolean.class).invoke(null,
                    schematic, new net.minecraft.core.BlockPos(n[6], n[7], n[8]), "radiante test", true, true);
                Object manager = Class.forName("fi.dy.masa.litematica.data.DataManager", true, loader)
                    .getMethod("getSchematicPlacementManager").invoke(null);
                manager.getClass().getMethod("addSchematicPlacement", placementType, boolean.class)
                    .invoke(manager, placement, false);
                RadianteClient.LOGGER.info("[dev] litematica placement at {},{},{}", n[6], n[7], n[8]);
            } catch (ReflectiveOperationException | RuntimeException e) {
                RadianteClient.LOGGER.warn("[dev] litematica placement failed", e);
            }
            return;
        }
        if (action.startsWith("jmwp=")) {
            // jmwp=x,y,z,name: a JourneyMap waypoint through its API, for testing the waypoint beams.
            String[] v = action.substring(5).split(",");
            try {
                Object waypoint = Class.forName("journeymap.api.v2.common.waypoint.WaypointFactory")
                    .getMethod("createWaypoint", String.class, net.minecraft.core.BlockPos.class, String.class,
                        net.minecraft.resources.ResourceKey.class, boolean.class)
                    .invoke(null, "radiante", new net.minecraft.core.BlockPos(Integer.parseInt(v[0]),
                        Integer.parseInt(v[1]), Integer.parseInt(v[2])), v[3], minecraft.level.dimension(), false);
                Class<?> api = Class.forName("journeymap.api.client.impl.ClientAPI");
                api.getMethod("addWaypoint", String.class,
                    Class.forName("journeymap.api.v2.common.waypoint.Waypoint"))
                    .invoke(api.getField("INSTANCE").get(null), "radiante", waypoint);
                RadianteClient.LOGGER.info("[dev] journeymap waypoint {}", v[3]);
            } catch (ReflectiveOperationException | RuntimeException e) {
                RadianteClient.LOGGER.warn("[dev] journeymap waypoint failed", e);
            }
            return;
        }
        if (action.equals("settings")) {
            minecraft.gui.setScreen(com.g2806.radiante.client.gui.RadianteOptionsScreen.create(minecraft.gui.screen(), minecraft.options));
            return;
        }
        if (action.equals("share")) {
            minecraft.gui.setScreen(com.g2806.radiante.client.gui.RadianteOptionsScreen.createShare(
                minecraft.gui.screen(), minecraft.options));
            return;
        }
        if (action.equals("shaderpacks")) {
            // The shader pack list, as the settings' Shader Packs button opens it; back to the settings when left.
            var options = minecraft.options;
            minecraft.gui.setScreen(new com.g2806.radiante.client.gui.ShaderPacksScreen(
                () -> new com.g2806.radiante.client.gui.RadianteOptionsScreen(null, options)));
            return;
        }
        if (action.startsWith("iris=")) {
            // iris=on|off: Iris's shaders switched through its API, as its own menu does (IrisCompat's round trip).
            try {
                Object api = Class.forName("net.irisshaders.iris.api.v0.IrisApi").getMethod("getInstance").invoke(null);
                Object config = api.getClass().getMethod("getConfig").invoke(api);
                config.getClass().getMethod("setShadersEnabledAndApply", boolean.class)
                    .invoke(config, action.substring(5).equals("on"));
                RadianteClient.LOGGER.info("[dev] iris shaders {}", action.substring(5));
            } catch (ReflectiveOperationException | RuntimeException e) {
                RadianteClient.LOGGER.warn("[dev] iris shaders not switched", e);
            }
            return;
        }
        if (action.equals("devicelost")) {
            // Makes (does not throw) Minecraft's lost-device exception, so its mixin and GpuCrashGuard's count run
            // without losing the GPU. The class moved between versions.
            for (String name : new String[] {"com.mojang.renderpearl.api.device.GpuDeviceLossException",
                "com.mojang.blaze3d.GpuDeviceLossException"}) {
                try {
                    Class.forName(name).getConstructor(String.class).newInstance("[dev] simulated");
                    RadianteClient.LOGGER.info("[dev] made {}", name);
                    return;
                } catch (ReflectiveOperationException ignored) {
                    // The other version's name.
                }
            }
            RadianteClient.LOGGER.warn("[dev] no lost-device exception class found");
            return;
        }
        if (action.equals("dumpattrs")) {
            // The ray tracing attributes a build of the active pack compiles with, as name=value lines in the log: the
            // SPIR-V bundle's variants (native/src/shader/spirv_bundle_variants.json) are taken from them.
            String[] values = com.g2806.radiante.client.pipeline.Pipeline.shaderPackValidationAttributes(
                com.g2806.radiante.client.pipeline.PipelineShaderPack.shaderPackPath());
            for (int i = 0; i + 1 < values.length; i += 2) {
                RadianteClient.LOGGER.info("[dev] attr {}={}", values[i], values[i + 1]);
            }
            return;
        }
        if (action.startsWith("shaderpack=")) {
            // shaderpack=shaderpacks/<pack>.zip (or "builtin"): switches pack at once, for comparing packs in one view.
            String path = action.substring(11);
            boolean changed = com.g2806.radiante.client.pipeline.PipelineShaderPack.selectShaderPack(path.equals("builtin")
                ? com.g2806.radiante.client.pipeline.PipelineShaderPack.builtInShaderPackPath() : path);
            if (changed && minecraft.level == null) {
                // Outside a world the change goes the way the Shader Packs screen's does: compiled on the worker.
                com.g2806.radiante.client.gui.BackgroundRebuild.apply(minecraft);
                RadianteClient.LOGGER.info("[dev] shader pack {} applied outside a world", path);
                return;
            }
            RadianteClient.LOGGER.info("[dev] shader pack {} rebuilt {}", path, changed && applyPipelineChange(true));
            return;
        }
        if (action.startsWith("code=")) {
            // code=<file>: the shared settings code in that file, for a player's own settings in one step.
            try {
                com.g2806.radiante.client.option.SettingsCode.Parsed code =
                    com.g2806.radiante.client.option.SettingsCode.parse(
                        java.nio.file.Files.readString(java.nio.file.Path.of(action.substring(5).trim())).trim());
                boolean rebuild = code != null && com.g2806.radiante.client.option.SettingsCode.apply(code);
                RadianteClient.LOGGER.info("[dev] settings code read {} rebuilt {}", code != null,
                    rebuild && applyPipelineChange(true));
            } catch (java.io.IOException e) {
                RadianteClient.LOGGER.error("[dev] the settings code {} could not be read", action.substring(5), e);
            }
            return;
        }
        if (action.startsWith("section=")) {
            // section=DEBUG: the settings screen on that section, for a screenshot of it.
            minecraft.gui.setScreen(com.g2806.radiante.client.gui.RadianteOptionsScreen.showingSection(
                minecraft.gui.screen(), minecraft.options, action.substring(8)));
            return;
        }
        if (action.startsWith("settings=")) {
            minecraft.gui.setScreen(com.g2806.radiante.client.gui.RadianteOptionsScreen.showingPreset(minecraft.gui.screen(),
                minecraft.options, com.g2806.radiante.client.pipeline.Presets.valueOf(action.substring(9))));
            return;
        }
        if (action.startsWith("delete=")) {
            com.g2806.radiante.client.download.UpscalerDownloads.delete(
                com.g2806.radiante.client.download.UpscalerDownloads.Component.valueOf(
                    action.substring(7).toUpperCase(java.util.Locale.ROOT)));
            return;
        }
        if (action.startsWith("upscaler=")) {
            // upscaler=offer:dlss: the download screen in one of its modes (offer, update, confirm, delete, switch...).
            String[] what = action.substring(9).toUpperCase(java.util.Locale.ROOT).split(":");
            minecraft.gui.setScreen(new com.g2806.radiante.client.gui.UpscalerDownloadScreen(minecraft.gui.screen(),
                com.g2806.radiante.client.download.UpscalerDownloads.Component.valueOf(what[1]),
                com.g2806.radiante.client.gui.UpscalerDownloadScreen.Mode.valueOf(what[0])));
            return;
        }
        if (action.startsWith("download=")) {
            // download=dlss / download=xess: what the download button does, for testing the downloader.
            var component = com.g2806.radiante.client.download.UpscalerDownloads.Component.valueOf(
                action.substring(9).toUpperCase(java.util.Locale.ROOT));
            com.g2806.radiante.client.download.UpscalerDownloads.start(component);
            minecraft.gui.setScreen(new com.g2806.radiante.client.gui.UpscalerDownloadScreen(minecraft.gui.screen(),
                component, com.g2806.radiante.client.gui.UpscalerDownloadScreen.Mode.CONFIRM));
            RadianteClient.LOGGER.info("[dev] download {} started", component.id);
            return;
        }
        if (action.startsWith("hdrmode=")) {
            com.g2806.radiante.client.hdr.HdrDisplay.devOverrideActive = Boolean.parseBoolean(action.substring(8));
            com.g2806.radiante.client.hdr.HdrDisplay.syncTarget();
            RadianteClient.LOGGER.info("[dev] hdrmode {}", com.g2806.radiante.client.hdr.HdrDisplay.devOverrideActive);
            return;
        }
        if (action.startsWith("hdrdisplay=")) {
            // hdrdisplay=1: as if Windows said the display is in HDR, to go over to it on a desktop in SDR; -1 asks again.
            com.g2806.radiante.client.hdr.HdrDisplay.devDisplayState = Integer.parseInt(action.substring(11));
            RadianteClient.LOGGER.info("[dev] hdrdisplay {}", action.substring(11));
            return;
        }
        if (action.startsWith("emfetf=")) {
            com.g2806.radiante.client.compat.emfetf.EmfEtfCompat.devForcePipeline =
                Boolean.parseBoolean(action.substring(7));
            RadianteClient.LOGGER.info("[dev] emfetf forcePipeline={}",
                com.g2806.radiante.client.compat.emfetf.EmfEtfCompat.devForcePipeline);
            return;
        }
        if (action.startsWith("holdforrt=")) {
            holdForRayTracing = Boolean.parseBoolean(action.substring(10));
            RadianteClient.LOGGER.info("[dev] hold for ray tracing {}", holdForRayTracing);
            return;
        }
        if (action.startsWith("hdrshot=")) {
            pendingHdrShot = action.substring(8);
            return;
        }
        if (action.startsWith("photo=")) {
            runPhotoAction(minecraft, action.substring(6));
            return;
        }
        if (action.equals("autotune")) {
            if (!(minecraft.gui.screen() instanceof com.g2806.radiante.client.gui.RadianteOptionsScreen)) {
                minecraft.gui.setScreen(com.g2806.radiante.client.gui.RadianteOptionsScreen.create(null, minecraft.options));
            }
            if (minecraft.gui.screen() instanceof com.g2806.radiante.client.gui.RadianteOptionsScreen opts) {
                opts.startOptimizeGpu();
                RadianteClient.LOGGER.info("[dev] autotune started");
            }
            return;
        }
        if (action.startsWith("compare=")) {
            String spec = action.substring(8);
            if (spec.equals("on")) {
                if (!(minecraft.gui.screen() instanceof com.g2806.radiante.client.gui.RadianteOptionsScreen)) {
                    minecraft.gui.setScreen(com.g2806.radiante.client.gui.RadianteOptionsScreen.create(null, minecraft.options));
                }
                if (minecraft.gui.screen() instanceof com.g2806.radiante.client.gui.RadianteOptionsScreen opts) {
                    opts.openCompare();
                    RadianteClient.LOGGER.info("[dev] compare on (baseline={}, captures={})",
                        com.g2806.radiante.client.gui.BeforeAfterPreview.hasBaseline(),
                        com.g2806.radiante.client.gui.BeforeAfterPreview.captureCount());
                }
            } else if (spec.equals("status")) {
                RadianteClient.LOGGER.info("[dev] compare status active={} baseline={} captures={}",
                    com.g2806.radiante.client.gui.BeforeAfterPreview.isActive(),
                    com.g2806.radiante.client.gui.BeforeAfterPreview.hasBaseline(),
                    com.g2806.radiante.client.gui.BeforeAfterPreview.captureCount());
            } else if (spec.equals("off")) {
                if (minecraft.gui.screen() instanceof com.g2806.radiante.client.gui.RadianteOptionsScreen opts) {
                    opts.exitCompare();
                } else {
                    com.g2806.radiante.client.gui.BeforeAfterPreview.setActive(false);
                }
                RadianteClient.LOGGER.info("[dev] compare off");
            } else if (spec.equals("offon")) {
                com.g2806.radiante.client.gui.BeforeAfterPreview.requestOffBaseline();
                RadianteClient.LOGGER.info("[dev] compare off/on capture");
            } else if (spec.equals("rebaseline")) {
                com.g2806.radiante.client.gui.BeforeAfterPreview.requestRebaseline();
                RadianteClient.LOGGER.info("[dev] compare rebaseline");
            } else if (spec.startsWith("split:")) {
                float frac = Float.parseFloat(spec.substring(6));
                com.g2806.radiante.client.gui.BeforeAfterPreview.setSplitFraction(frac);
                RadianteClient.LOGGER.info("[dev] compare split {}", frac);
            } else if (spec.startsWith("tunable:")) {
                String[] parts = spec.substring(8).split(":");
                if (!(minecraft.gui.screen() instanceof com.g2806.radiante.client.gui.RadianteOptionsScreen)) {
                    minecraft.gui.setScreen(com.g2806.radiante.client.gui.RadianteOptionsScreen.create(null, minecraft.options));
                }
                if (minecraft.gui.screen() instanceof com.g2806.radiante.client.gui.RadianteOptionsScreen opts) {
                    opts.stageTunable(parts[0], Integer.parseInt(parts[1]));
                    RadianteClient.LOGGER.info("[dev] compare staged tunable {}={}", parts[0], parts[1]);
                }
            }
            return;
        }
        if (action.startsWith("burst=")) {
            String[] v = action.substring(6).split(",");
            burstName = v[0];
            burstFrames = Integer.parseInt(v[1]);
            burstSwitchFrame = Integer.parseInt(v[2]);
            burstSlot = Integer.parseInt(v[3]);
            burstLeft = burstFrames;
        } else if (action.startsWith("shot=")) {
            String name = action.substring(5) + ".png";
            Screenshot.grab(minecraft.gameDirectory, name, minecraft.gameRenderer.mainRenderTarget(), 1,
                message -> RadianteClient.LOGGER.info("[dev] screenshot {}", name));
        } else if (action.startsWith("cmd=/")) {
            minecraft.player.connection.sendCommand(action.substring(5));
            RadianteClient.LOGGER.info("[dev] command {}", action.substring(4));
        } else if (action.startsWith("window=")) {
            // window=WxH: resizes the window, for what a resize does to the renderer's images.
            String[] size = action.substring(7).split("x");
            minecraft.getWindow().setWindowed(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
            RadianteClient.LOGGER.info("[dev] window {}", action.substring(7));
        } else if (action.startsWith("ccmd=/")) {
            // A client command (/radiante ...), which cmd= sends past to the server; on Fabric, by its dispatcher.
            try {
                var dispatcher = (com.mojang.brigadier.CommandDispatcher<Object>) Class.forName(
                    "net.fabricmc.fabric.api.client.command.v2.ClientCommands").getMethod("getActiveDispatcher")
                    .invoke(null);
                int result = dispatcher.execute(action.substring(6), minecraft.getConnection().getSuggestionsProvider());
                RadianteClient.LOGGER.info("[dev] client command {}: {}", action.substring(5), result);
            } catch (ReflectiveOperationException | com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                RadianteClient.LOGGER.warn("[dev] client command {} failed", action.substring(5), e);
            }
        } else if (action.startsWith("break=")) {
            String[] v = action.substring(6).split(",");
            minecraft.level.destroyBlockProgress(-4242, new net.minecraft.core.BlockPos(Integer.parseInt(v[0]),
                Integer.parseInt(v[1]), Integer.parseInt(v[2])), Integer.parseInt(v[3]));
        } else if (action.startsWith("fps=")) {
            // Frames drawn in the last second, for comparing settings from a fixed camera.
            // The GPU's own time per pass (timestamps) as well, which does not move with what the CPU is doing.
            // And the renderer's video memory, for what a setting or a resource pack costs there.
            RadianteClient.LOGGER.info("[dev] fps {} {} presented {} gpu {} vram {} MB", action.substring(4),
                minecraft.getFps(), com.g2806.radiante.client.render.FrameGeneration.presentedFrameRate(),
                com.g2806.radiante.client.pipeline.Pipeline.gpuStats(),
                com.g2806.radiante.client.pipeline.Pipeline.sceneStats()[2]);
        } else if (action.startsWith("frames=")) {
            // frames=start:<label> ... frames=stop: every traced frame's time in between, logged as the average
            // frame rate, the 1% low (the frame rate of the slowest hundredth of the frames), the 99th percentile and
            // worst frame time, the frames over twice the median (hitches), and the median time of the level's render
            // on the render thread, with the GPU's own times.
            String arg = action.substring(7);
            if (arg.startsWith("start")) {
                recordingLabel = arg.length() > 6 ? arg.substring(6) : "";
                lastFrameNs = 0L;
                recordedFrames = 0;
            } else {
                logFrameTimes(minecraft);
                recordedFrames = -1;
            }
        } else if (action.startsWith("rainmv=")) {
            com.g2806.radiante.client.render.EntityWeather.rainMotion = Boolean.parseBoolean(action.substring(7));
        } else if (action.startsWith("hold=") || action.startsWith("release=")) {
            // hold=forward / release=forward (also sprint, jump): walk in a test world to see bobbing and motion.
            boolean down = action.startsWith("hold=");
            String key = action.substring(action.indexOf('=') + 1);
            net.minecraft.client.KeyMapping mapping = switch (key) {
                case "sprint" -> minecraft.options.keySprint;
                case "jump" -> minecraft.options.keyJump;
                case "back" -> minecraft.options.keyDown;
                default -> minecraft.options.keyUp;
            };
            mapping.setDown(down);
            RadianteClient.LOGGER.info("[dev] {} {}", down ? "hold" : "release", key);
        } else if (action.startsWith("glide=")) {
            // glide=frames,yaw,pitch,dx,dy,dz,shot: move the camera by that step on each of so many frames, then take
            // the screenshot (see frame()).
            String[] v = action.substring(6).split(",");
            for (int i = 0; i < GLIDE_STEP.length; i++) {
                GLIDE_STEP[i] = Double.parseDouble(v[i + 1]);
            }
            glideShot = v[6];
            glideFrames = Integer.parseInt(v[0]);
            RadianteClient.LOGGER.info("[dev] glide {}", action.substring(6));
        } else if (action.startsWith("vsync=")) {
            // vsync=false: frames as fast as they render, for measuring.
            minecraft.options.enableVsync().set(Boolean.parseBoolean(action.substring(6)));
            minecraft.options.framerateLimit().set(260);
            // A script gives no input: left at AFK, the game drops to 30 frames a second after a minute.
            minecraft.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
            RadianteClient.LOGGER.info("[dev] vsync {}", action.substring(6));
        } else if (action.startsWith("scroll=")) {
            // scroll=x,y,amount: the mouse wheel over the open screen at GUI coordinates (negative scrolls down).
            String[] xya = action.substring(7).split(",");
            if (minecraft.gui.screen() != null) {
                minecraft.gui.screen().mouseScrolled(Double.parseDouble(xya[0]), Double.parseDouble(xya[1]), 0.0,
                    Double.parseDouble(xya[2]));
            }
        } else if (action.equals("close")) {
            // Closes whatever screen is open (a controller mod can open the inventory in a capture run).
            minecraft.gui.setScreen(null);
        } else if (action.equals("leave")) {
            // Leaves the open screen the way Esc does, so the settings screen applies what was changed on it.
            if (minecraft.gui.screen() != null) {
                minecraft.gui.screen().onClose();
            }
        } else if (action.startsWith("pad=")) {
            DevGamepad.run(action.substring(4));
        } else if (action.startsWith("key=")) {
            // key=up / down / left / right / enter / space / tab / esc / delete / f, optionally ",shift": the key pressed and let
            // go on the open screen, as a keyboard (or a controller mod that presses keys) does.
            String[] parts = action.substring(4).split(",");
            int[] codes = switch (parts[0]) {
                case "up" -> new int[] {com.mojang.blaze3d.platform.InputConstants.KEY_UP, 0x40000052};
                case "down" -> new int[] {com.mojang.blaze3d.platform.InputConstants.KEY_DOWN, 0x40000051};
                case "left" -> new int[] {com.mojang.blaze3d.platform.InputConstants.KEY_LEFT, 0x40000050};
                case "right" -> new int[] {com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT, 0x4000004F};
                case "enter" -> new int[] {com.mojang.blaze3d.platform.InputConstants.KEY_RETURN, 13};
                case "space" -> new int[] {com.mojang.blaze3d.platform.InputConstants.KEY_SPACE, 32};
                case "tab" -> new int[] {com.mojang.blaze3d.platform.InputConstants.KEY_TAB, 9};
                case "esc" -> new int[] {com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE, 27};
                case "delete" -> new int[] {com.mojang.blaze3d.platform.InputConstants.KEY_DELETE, 127};
                case "f" -> new int[] {com.mojang.blaze3d.platform.InputConstants.KEY_F, 102};
                default -> null;
            };
            var screen = minecraft.gui.screen();
            if (codes != null && screen != null) {
                // Shift's modifier bit, as the event carries it.
                int modifiers = parts.length > 1 && parts[1].equals("shift") ? 1 : 0;
                var event = VersionCompat.keyEvent(codes[0], codes[1], modifiers);
                boolean used = screen.keyPressed(event);
                screen.keyReleased(event);
                RadianteClient.LOGGER.info("[dev] key {} on {}: {}", action.substring(4),
                    screen.getClass().getSimpleName(), used ? "used" : "not used");
            }
        } else if (action.startsWith("nav=")) {
            // nav=up / down / left / right: a focus move asked of the open screen and carried out, the way
            // Controlify (and controller mods like it) move through a screen, with no key pressed.
            var screen = minecraft.gui.screen();
            if (screen != null) {
                var direction = net.minecraft.client.gui.navigation.ScreenDirection.valueOf(
                    action.substring(4).toUpperCase(java.util.Locale.ROOT));
                var path = screen.nextFocusPath(
                    new net.minecraft.client.gui.navigation.FocusNavigationEvent.ArrowNavigation(direction));
                if (path != null) {
                    screen.clearFocus();
                    path.applyFocus(true);
                }
                RadianteClient.LOGGER.info("[dev] nav {} on {}: focus {}", direction, screen.getClass().getSimpleName(),
                    screen.getFocused() == null ? "none" : screen.getFocused().getClass().getSimpleName());
            }
        } else if (action.startsWith("press=")) {
            // Presses the first button on the open screen whose label contains the text.
            if (minecraft.gui.screen() != null) {
                pressButton(minecraft.gui.screen(), action.substring(6));
            }
        } else if (action.startsWith("chars=")) {
            // chars=text: typed into the open screen's focused field, e.g. the settings search ('+' for a space).
            var screen = minecraft.gui.screen();
            if (screen != null) {
                action.substring(6).replace('+', ' ').codePoints().forEach(
                    codepoint -> screen.charTyped(new net.minecraft.client.input.CharacterEvent(codepoint)));
            }
        } else if (action.startsWith("click=")) {
            // A left click on the open screen at GUI coordinates, pressed and released.
            String[] xy = action.substring(6).split(",");
            if (minecraft.gui.screen() != null) {
                var event = new net.minecraft.client.input.MouseButtonEvent(Double.parseDouble(xy[0]),
                    Double.parseDouble(xy[1]), new net.minecraft.client.input.MouseButtonInfo(
                    com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0));
                minecraft.gui.screen().mouseClicked(event, false);
                // The press may have closed it.
                var after = minecraft.gui.screen();
                if (after != null) {
                    after.mouseReleased(event);
                }
                RadianteClient.LOGGER.info("[dev] click {} on {}", action.substring(6),
                    after == null ? "no screen" : after.getClass().getSimpleName());
            }
        } else if (action.startsWith("drag=")) {
            // drag=x1,y1,x2,y2: pressed at one point of the open screen, moved to the other in ten steps and let go, as a
            // finger does.
            String[] at = action.substring(5).split(",");
            var screen = minecraft.gui.screen();
            if (screen != null) {
                double x = Double.parseDouble(at[0]);
                double y = Double.parseDouble(at[1]);
                double stepX = (Double.parseDouble(at[2]) - x) / 10.0;
                double stepY = (Double.parseDouble(at[3]) - y) / 10.0;
                var info = new net.minecraft.client.input.MouseButtonInfo(
                    com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0);
                screen.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(x, y, info), false);
                for (int i = 1; i <= 10; i++) {
                    screen.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(x + stepX * i, y + stepY * i, info),
                        stepX, stepY);
                }
                screen.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(x + stepX * 10, y + stepY * 10, info));
                RadianteClient.LOGGER.info("[dev] drag {} on {}", action.substring(5), screen.getClass().getSimpleName());
            }
        } else if (action.startsWith("vopt=")) {
            // vopt=accessor=value: a vanilla video option by its accessor on Options (ambientOcclusion, mipmapLevels,
            // entityShadows...), set as its own button sets it, so its reload runs. Not saved.
            String[] parts = action.substring(5).split("=", 2);
            try {
                @SuppressWarnings("unchecked")
                net.minecraft.client.OptionInstance<Object> option = (net.minecraft.client.OptionInstance<Object>)
                    net.minecraft.client.Options.class.getMethod(parts[0]).invoke(minecraft.options);
                Object current = option.get();
                Object value = current instanceof Boolean ? Boolean.parseBoolean(parts[1])
                    : current instanceof Integer ? Integer.parseInt(parts[1])
                    : current instanceof Double ? Double.parseDouble(parts[1])
                    : current instanceof Enum<?> e ? Enum.valueOf(e.getDeclaringClass(), parts[1]) : parts[1];
                option.set(value);
                RadianteClient.LOGGER.info("[dev] vanilla option {} {} -> {}", parts[0], current, value);
            } catch (ReflectiveOperationException | RuntimeException e) {
                RadianteClient.LOGGER.warn("[dev] vanilla option {} not set", action, e);
            }
        } else if (action.startsWith("rd=")) {
            long startNs = System.nanoTime();
            minecraft.options.renderDistance().set(Integer.parseInt(action.substring(3)));
            RadianteClient.LOGGER.info("[dev] render distance {} ({} ms)", action.substring(3),
                String.format(java.util.Locale.ROOT, "%.2f", (System.nanoTime() - startNs) / 1_000_000.0));
        } else if (action.startsWith("pipe=")) {
            // pipe=dlss:<index> | fog:<bool> | clouds:<index> - shader pack settings, applied at once (see
            // applyPipelineChange), for benchmarks.
            String[] parts = action.substring(5).split(":", 2);
            boolean changed = switch (parts[0]) {
                case "dlss" -> com.g2806.radiante.client.pipeline.PipelineSettings.setDlssMode(
                    com.g2806.radiante.client.pipeline.PipelineSettings.DLSS_MODES.get(Integer.parseInt(parts[1])));
                case "fog" -> com.g2806.radiante.client.pipeline.PipelineSettings.setVolumetricFog(Boolean.parseBoolean(parts[1]));
                // view:<debug view>, or view:off.
                case "view" -> com.g2806.radiante.client.pipeline.Pipeline.setDebugView(parts[1]);
                // preset:<preset key>, e.g. the NRD + FSR pipeline.
                case "preset" -> {
                    com.g2806.radiante.client.pipeline.Pipeline.switchToPresetMode(parts[1]);
                    yield true;
                }
                case "clouds" -> com.g2806.radiante.client.pipeline.PipelineSettings.setCloudMode(
                    com.g2806.radiante.client.pipeline.PipelineSettings.CLOUD_MODES.get(Integer.parseInt(parts[1])));
                // attr:<attribute name>:<value>, any shader pack attribute.
                case "attr" -> {
                    String[] nameValue = parts[1].split(":", 2);
                    yield com.g2806.radiante.client.pipeline.PipelineSettings.setShaderPackValue(nameValue[0], nameValue[1]);
                }
                // mattr:<module name>:<attribute name>:<value>, any module's attribute.
                case "mattr" -> {
                    String[] mv = parts[1].split(":", 3);
                    yield com.g2806.radiante.client.pipeline.PipelineSettings.setModuleValue(mv[0], mv[1], mv[2]);
                }
                default -> false;
            };
            // A preset switch assembles a new pipeline, so it is always built.
            boolean rebuilt = changed && applyPipelineChange(parts[0].equals("preset"));
            RadianteClient.LOGGER.info("[dev] pipeline {} rebuilt {}{}", action.substring(5), rebuilt,
                changed && !rebuilt ? " (runtime)" : "");
        } else if (action.startsWith("rt=")) {
            // As the toggle key does it (RadianteClient), without touching the saved options.
            com.g2806.radiante.client.option.Options.rayTracingEnabled = Boolean.parseBoolean(action.substring(3));
            minecraft.levelExtractor.allChanged();
            RadianteClient.LOGGER.info("[dev] ray tracing {}",
                com.g2806.radiante.client.option.Options.rayTracingEnabled);
        } else if (action.startsWith("opt=")) {
            // opt=field=value: any Radiante option, for comparing looks in one run. Not saved.
            String[] parts = action.substring(4).split("=", 2);
            try {
                java.lang.reflect.Field field =
                    com.g2806.radiante.client.option.Options.class.getField(parts[0]);
                Class<?> type = field.getType();
                Object value = type == boolean.class ? Boolean.parseBoolean(parts[1])
                    : type == int.class ? Integer.parseInt(parts[1])
                    : type == float.class ? Float.parseFloat(parts[1]) : parts[1];
                // Through the option's own setter where it has one (set<Field>(value, write)), which is what hands
                // the value to the renderer; a plain field otherwise, read where it is used.
                String setter = "set" + Character.toUpperCase(parts[0].charAt(0)) + parts[0].substring(1);
                long startNs = System.nanoTime();
                try {
                    com.g2806.radiante.client.option.Options.class.getMethod(setter, type, boolean.class)
                        .invoke(null, value, false);
                } catch (NoSuchMethodException noSetter) {
                    field.set(null, value);
                }
                RadianteClient.LOGGER.info("[dev] option {} = {} ({} ms)", parts[0], value,
                    String.format(java.util.Locale.ROOT, "%.2f", (System.nanoTime() - startNs) / 1_000_000.0));
            } catch (ReflectiveOperationException | RuntimeException e) {
                RadianteClient.LOGGER.warn("[dev] option {} not set", action, e);
            }
        } else if (action.startsWith("reflex=")) {
            // reflex=N: NVIDIA Reflex off (0), on (1) or on with Boost (2), handed over as the settings screen does.
            // Not saved.
            com.g2806.radiante.client.option.Options.reflexMode = Integer.parseInt(action.substring(7));
            com.g2806.radiante.client.render.FrameGeneration.applyReflex();
            RadianteClient.LOGGER.info("[dev] reflex mode {}", com.g2806.radiante.client.option.Options.reflexMode);
        } else if (action.startsWith("framegen=")) {
            // framegen=N: N generated frames per rendered one (0 off), as the settings screen applies it. Not saved.
            int frames = Integer.parseInt(action.substring(9));
            if (frames > 0) {
                com.g2806.radiante.client.option.Options.generatedFrames = frames;
            }
            com.g2806.radiante.client.render.FrameGeneration.setGeneratedFrames(frames);
            RadianteClient.LOGGER.info("[dev] frame generation {} (max {})", frames,
                com.g2806.radiante.client.render.FrameGeneration.maxGeneratedFrames());
        } else if (action.startsWith("packs=")) {
            String value = action.substring(6);
            // The options list is only read at startup; the repository's selection is what a reload applies.
            var repository = minecraft.getResourcePackRepository();
            List<String> selected = new ArrayList<>();
            if (!value.equals("none")) {
                for (String pack : value.split(",")) {
                    selected.add(pack);
                }
            }
            // NeoForge lays the mods' own resources over everything when the list does not name them; in a player's list they
            // are right after vanilla's, under the packs.
            if (!selected.contains("mod_resources") && repository.getAvailableIds().contains("mod_resources")) {
                selected.add(selected.isEmpty() || !selected.getFirst().equals("vanilla") ? 0 : 1, "mod_resources");
            }
            repository.setSelected(selected);
            minecraft.options.updateResourcePacks(repository);
            RadianteClient.LOGGER.info("[dev] packs {}", value);
        } else if (action.startsWith("packsky=")) {
            // packsky=<sky fog end>[,<cloud fog end>]: a server pack's sky without its server; 0 leaves it to the world.
            String[] ends = action.substring(8).split(",");
            com.g2806.radiante.client.render.PackSky.setDevSignal(Float.parseFloat(ends[0]),
                ends.length > 1 ? Float.parseFloat(ends[1]) : 2048.0f);
            RadianteClient.LOGGER.info("[dev] pack sky signal {}", action.substring(8));
        } else if (action.startsWith("title=")) {
            // Says on the window that a script is at work, so nobody closes it; Minecraft sets its own when it changes.
            minecraft.getWindow().setTitle(action.substring(6));
        } else if (action.equals("reload")) {
            minecraft.reloadResourcePacks();
            RadianteClient.LOGGER.info("[dev] reload");
        } else if (action.startsWith("rejoin=")) {
            // Leave to the title screen and open the test world again; world ticks pause meanwhile.
            minecraft.disconnectFromWorld(net.minecraft.client.multiplayer.ClientLevel.DEFAULT_QUIT_MESSAGE);
            RadianteClient.LOGGER.info("[dev] left the world");
            openOrCreateTestWorld(minecraft, action.substring(7));
        } else if (action.startsWith("testworld=")) {
            openOrCreateTestWorld(minecraft, action.substring(10));
        } else if (action.startsWith("connect=")) {
            // connect=<port>: a test server on this machine, and no other, for what a singleplayer world cannot show.
            String address = "127.0.0.1:" + Integer.parseInt(action.substring(8));
            onTestServer = true;
            net.minecraft.client.gui.screens.ConnectScreen.startConnecting(
                new net.minecraft.client.gui.screens.TitleScreen(), minecraft,
                net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address),
                new net.minecraft.client.multiplayer.ServerData("Radiante test", address,
                    net.minecraft.client.multiplayer.ServerData.Type.OTHER), false, null);
            RadianteClient.LOGGER.info("[dev] connect {}", address);
        } else if (action.startsWith("join=")) {
            String levelId = action.substring(5);
            minecraft.createWorldOpenFlows().openWorld(levelId, () -> RadianteClient.LOGGER.info("[dev] join failed"));
            RadianteClient.LOGGER.info("[dev] join {}", levelId);
        } else if (action.startsWith("hud=")) {
            // hud=false hides the whole interface (F1), for captures that are compared pixel for pixel.
            if (minecraft.gui.hud.isHidden() == Boolean.parseBoolean(action.substring(4))) {
                minecraft.gui.hud.toggle();
            }
            RadianteClient.LOGGER.info("[dev] hud {}", action.substring(4));
        } else if (action.startsWith("fov=")) {
            minecraft.options.fov().set(Integer.parseInt(action.substring(4)));
            RadianteClient.LOGGER.info("[dev] fov {}", action.substring(4));
        } else if (action.startsWith("slot=")) {
            int slot = Integer.parseInt(action.substring(5));
            minecraft.player.getInventory().setSelectedSlot(slot);
            RadianteClient.LOGGER.info("[dev] slot {}", slot);
        } else if (action.startsWith("debug=")) {
            String value = action.substring(6);
            var entry = switch (value) {
                case "hitboxes" -> net.minecraft.client.gui.components.debug.DebugScreenEntries.ENTITY_HITBOXES;
                case "chunkborders" -> net.minecraft.client.gui.components.debug.DebugScreenEntries.CHUNK_BORDERS;
                default -> null;
            };
            // debug=overlay: the F3 screen, shown or hidden as F3 does.
            if (value.equals("overlay")) {
                minecraft.debugEntries.toggleDebugOverlay();
            }
            if (entry != null) {
                minecraft.debugEntries.toggleStatus(entry);
            }
            RadianteClient.LOGGER.info("[dev] debug {}", value);
        } else if (action.startsWith("camera=")) {
            String value = action.substring(7);
            minecraft.options.setCameraType(value.equals("third") ?
                    net.minecraft.client.CameraType.THIRD_PERSON_BACK :
                    value.equals("front") ? net.minecraft.client.CameraType.THIRD_PERSON_FRONT :
                                            net.minecraft.client.CameraType.FIRST_PERSON);
            RadianteClient.LOGGER.info("[dev] camera {}", value);
        } else if (action.equals("options")) {
            minecraft.gui.setScreen(com.g2806.radiante.client.gui.RadianteOptionsScreen.create(null, minecraft.options));
            RadianteClient.LOGGER.info("[dev] options screen");
        } else if (action.equals("warmup")) {
            com.g2806.radiante.client.gui.PipelineWarmUp.force();
            RadianteClient.LOGGER.info("[dev] warm-up forced");
        } else if (action.equals("fps")) {
            RadianteClient.LOGGER.info("[dev] fps {} at tick {}", minecraft.getFps(), worldTicks);
        } else if (action.equals("quit")) {
            minecraft.stop();
        }
    }

    /**
     * Changed pipeline settings reach the renderer as the settings screen hands them over: built anew when something
     * compiled in changed ({@code structural}, or what Pipeline noted), otherwise pushed live, so scripts test that
     * path too. Saved either way, as a build saves. True when it was built.
     */
    private static boolean applyPipelineChange(boolean structural) {
        if (structural || com.g2806.radiante.client.pipeline.PipelineBuild.takeStructuralChange()
            || !com.g2806.radiante.client.pipeline.PipelineBuild.pushRuntimeChanges()) {
            // While a build runs the screen leaves the change to its end; building here would wait for it.
            if (com.g2806.radiante.client.gui.PipelineCompile.running()) {
                com.g2806.radiante.client.gui.BackgroundRebuild.apply(Minecraft.getInstance());
            } else {
                com.g2806.radiante.client.pipeline.PipelineBuild.build();
            }
            return true;
        }
        com.g2806.radiante.client.pipeline.Pipeline.savePipeline();
        return false;
    }

    private static boolean pressButton(net.minecraft.client.gui.components.events.ContainerEventHandler parent,
        String text) {
        for (net.minecraft.client.gui.components.events.GuiEventListener child : parent.children()) {
            if (child instanceof net.minecraft.client.gui.components.AbstractButton button
                && button.getMessage().getString().contains(text)) {
                button.onPress(new net.minecraft.client.input.MouseButtonInfo(
                    com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0));
                RadianteClient.LOGGER.info("[dev] pressed {}", button.getMessage().getString());
                return true;
            }
            if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler container
                && pressButton(container, text)) {
                return true;
            }
        }
        return false;
    }

    private static void runPhotoAction(Minecraft minecraft, String spec) {
        if (spec.equals("open")) {
            boolean ok = com.g2806.radiante.client.gui.PhotoModeScreen.open(minecraft, null);
            RadianteClient.LOGGER.info("[dev] photo open -> {}", ok);
            return;
        }
        if (spec.equals("enter")) {
            boolean ok = com.g2806.radiante.client.photo.PhotoMode.enter(minecraft);
            RadianteClient.LOGGER.info("[dev] photo enter -> {}", ok);
            return;
        }
        if (spec.equals("close")) {
            com.g2806.radiante.client.photo.PhotoMode.exit();
            if (minecraft.gui.screen() instanceof com.g2806.radiante.client.gui.PhotoModeScreen) {
                minecraft.gui.setScreen(null);
            }
            RadianteClient.LOGGER.info("[dev] photo close");
            return;
        }
        if (spec.startsWith("pose:")) {
            String[] p = spec.substring(5).split(",");
            com.g2806.radiante.client.photo.PhotoMode.setCameraPose(
                Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]),
                Float.parseFloat(p[3]), Float.parseFloat(p[4]), p.length > 5 ? Float.parseFloat(p[5]) : 0.0f);
            RadianteClient.LOGGER.info("[dev] photo pose {}", spec.substring(5));
            return;
        }
        if (spec.startsWith("lens:")) {
            String[] p = spec.substring(5).split(",");
            com.g2806.radiante.client.photo.PhotoMode.setApertureRadius(Float.parseFloat(p[0]));
            com.g2806.radiante.client.photo.PhotoMode.setFocusDistance(Float.parseFloat(p[1]));
            if (p.length > 2) com.g2806.radiante.client.photo.PhotoMode.setBlades(Integer.parseInt(p[2]));
            if (p.length > 3) com.g2806.radiante.client.photo.PhotoMode.setBladeRotationDegrees(Float.parseFloat(p[3]));
            RadianteClient.LOGGER.info("[dev] photo lens {}", spec.substring(5));
            return;
        }
        if (spec.startsWith("fov:")) {
            com.g2806.radiante.client.photo.PhotoMode.setFovDegrees(Float.parseFloat(spec.substring(4)));
            RadianteClient.LOGGER.info("[dev] photo fov {}", spec.substring(4));
            return;
        }
        if (spec.startsWith("exposure:")) {
            com.g2806.radiante.client.photo.PhotoMode.setExposureBias(Float.parseFloat(spec.substring(9)));
            RadianteClient.LOGGER.info("[dev] photo exposure {} (samples={})", spec.substring(9),
                com.g2806.radiante.client.photo.PhotoMode.sampleCount());
            return;
        }
        if (spec.startsWith("samples:")) {
            com.g2806.radiante.client.photo.PhotoMode.setTargetSamples(Integer.parseInt(spec.substring(8)));
            RadianteClient.LOGGER.info("[dev] photo target samples {}", spec.substring(8));
            return;
        }
        if (spec.equals("hideui")) {
            // H, as the player hides the panels for an unobstructed picture.
            if (minecraft.gui.screen() instanceof com.g2806.radiante.client.gui.PhotoModeScreen screen) {
                screen.keyPressed(VersionCompat.keyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_H, 104, 0));
            }
            return;
        }
        if (spec.startsWith("freeze:")) {
            com.g2806.radiante.client.photo.PhotoMode.setFrozen(minecraft, Boolean.parseBoolean(spec.substring(7)));
            RadianteClient.LOGGER.info("[dev] photo freeze {}", com.g2806.radiante.client.photo.PhotoMode.isFrozen());
            return;
        }
        if (spec.startsWith("tab:")) {
            if (minecraft.gui.screen() instanceof com.g2806.radiante.client.gui.PhotoModeScreen screen) {
                screen.show(com.g2806.radiante.client.gui.PhotoModeScreen.Tab.valueOf(spec.substring(4)));
            }
            return;
        }
        if (spec.startsWith("look:")) {
            com.g2806.radiante.client.photo.PhotoCinema.setLook(minecraft,
                com.g2806.radiante.client.photo.PhotoCinema.Look.valueOf(spec.substring(5)));
            return;
        }
        if (spec.startsWith("detail:")) {
            com.g2806.radiante.client.photo.PhotoMode.setDetail(
                com.g2806.radiante.client.photo.PhotoMode.Detail.valueOf(spec.substring(7)));
            RadianteClient.LOGGER.info("[dev] photo detail {}", spec.substring(7));
            return;
        }
        if (spec.startsWith("denoise:")) {
            com.g2806.radiante.client.photo.PhotoMode.setDenoise(Boolean.parseBoolean(spec.substring(8)));
            RadianteClient.LOGGER.info("[dev] photo denoise {}", spec.substring(8));
            return;
        }
        if (spec.startsWith("focusclick:")) {
            String[] xy = spec.substring(11).split(",");
            int gw = minecraft.getWindow().getGuiScaledWidth();
            int gh = minecraft.getWindow().getGuiScaledHeight();
            double gx = Double.parseDouble(xy[0]) * gw;
            double gy = Double.parseDouble(xy[1]) * gh;
            com.g2806.radiante.client.photo.PhotoMode.focusAtScreenPoint(minecraft, gx, gy, gw, gh);
            RadianteClient.LOGGER.info("[dev] photo focusclick {} -> focus={}", spec.substring(11),
                com.g2806.radiante.client.photo.PhotoMode.focusDistance());
            return;
        }
        if (spec.equals("frame") || spec.equals("guides") || spec.equals("lens") || spec.equals("weather")) {
            switch (spec) {
                case "frame" -> com.g2806.radiante.client.photo.PhotoCinema.cycleFrame(1);
                case "guides" -> com.g2806.radiante.client.photo.PhotoCinema.cycleGuides(1);
                case "lens" -> com.g2806.radiante.client.photo.PhotoCinema.cycleLens(1);
                default -> com.g2806.radiante.client.photo.PhotoCinema.cycleWeather(minecraft, 1);
            }
            RadianteClient.LOGGER.info("[dev] photo {} -> frame {} guides {} fov {}", spec,
                com.g2806.radiante.client.photo.PhotoCinema.frame().label(),
                com.g2806.radiante.client.photo.PhotoCinema.guides(),
                com.g2806.radiante.client.photo.PhotoMode.fovDegrees());
            return;
        }
        if (spec.startsWith("time:")) {
            com.g2806.radiante.client.photo.PhotoCinema.setDayTime(minecraft, Long.parseLong(spec.substring(5)));
            RadianteClient.LOGGER.info("[dev] photo time {}", spec.substring(5));
            return;
        }
        if (spec.startsWith("png:")) {
            // The PNG alone, without the EXR beside it.
            com.g2806.radiante.client.photo.PhotoMode.requestSaveNamed(minecraft, spec.substring(4), true, false, true,
                false);
            RadianteClient.LOGGER.info("[dev] photo png queued {}", spec.substring(4));
            return;
        }
        if (spec.startsWith("save:")) {
            String stem = spec.substring(5);
            com.g2806.radiante.client.photo.PhotoMode.requestSaveNamed(minecraft, stem, true, true, true, false);
            RadianteClient.LOGGER.info("[dev] photo save queued {}", stem);
            return;
        }
        if (spec.equals("status")) {
            com.g2806.radiante.client.photo.PhotoMode.pollStatus();
            RadianteClient.LOGGER.info("[dev] photo status active={} frozen={} held={} paused={} samples={}/{} focus={} banner='{}'",
                com.g2806.radiante.client.photo.PhotoMode.isActive(),
                com.g2806.radiante.client.photo.PhotoMode.isFrozen(),
                com.g2806.radiante.client.photo.PhotoFreeze.heldPackets(), minecraft.isPaused(),
                com.g2806.radiante.client.photo.PhotoMode.sampleCount(),
                com.g2806.radiante.client.photo.PhotoMode.targetSamples(),
                com.g2806.radiante.client.photo.PhotoMode.focusDistance(),
                com.g2806.radiante.client.photo.PhotoMode.activeBannerText());
        }
    }

    private static volatile long lastTickNanos;
    private static Thread stallWatcher;

    /** Development: logs where the render thread is while it has not ticked for over a second. */
    private static void startStallWatcher(Thread renderThread) {
        stallWatcher = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    return;
                }
                long stalledMs = (System.nanoTime() - lastTickNanos) / 1_000_000L;
                if (stalledMs < 1000) {
                    continue;
                }
                StringBuilder trace = new StringBuilder();
                StackTraceElement[] stack = renderThread.getStackTrace();
                for (int i = 0; i < Math.min(14, stack.length); i++) {
                    trace.append(" <- ").append(stack[i]);
                }
                RadianteClient.LOGGER.info("[dev] render thread stalled {} ms:{}", stalledMs, trace);
            }
        }, "Radiante dev stall watcher");
        stallWatcher.setDaemon(true);
        stallWatcher.start();
    }
}
