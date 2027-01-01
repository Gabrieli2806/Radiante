package com.g2806.radiante.client;

import com.g2806.radiante.client.gui.RadianteOptionsScreen;
import com.g2806.radiante.client.render.RadianteRenderer;
import com.g2806.radiante.compat.VersionCompat;
import com.g2806.radiante.platform.RadiantePlatform;
import net.minecraft.client.Minecraft;

import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.pipeline.Pipeline;
import com.g2806.radiante.client.proxy.vulkan.RendererProxy;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.FileSystem;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.slf4j.Logger;

/**
 * Radiante's client side, independent of the mod loader. Each loader module calls {@link #init()} from its client
 * entrypoint, registers {@link RadianteKeys}, and calls {@link #onEndClientTick} at the end of every client tick.
 */
public final class RadianteClient {

    public static final Logger LOGGER = LogUtils.getLogger();
    private static final String NATIVE_RESOURCE_ROOT = "/radiante-native";

    public static Path radianceDir;
    // Both are set under the lock of ensureNativeLoaded and read without it from the render thread and the mixins.
    private static volatile boolean nativeLoaded = false;
    /** Set once loading was tried, so a failed load is not tried (and logged) again on every call. */
    private static volatile boolean nativeAttempted = false;
    /** Why the native renderer is not loaded: UNSUPPORTED_PLATFORM, NATIVE_LOAD_FAILED or SODIUM; null while it is fine. */
    private static RadianteRenderer.Failure nativeFailure;
    /** The operating system and CPU as detected, for the warning screen. */
    private static String platform = "";

    private RadianteClient() {
    }

    public static void init() {
        ensureNativeLoaded();
        if (!nativeLoaded) {
            // Nothing that reaches the native renderer may run: the game goes on with Minecraft's own renderer, and
            // only the warning screen, the key bindings and the settings entry (which then explains why) remain.
            DevHooks.register();
            LOGGER.info("Radiante {} running on {} without its renderer ({})", RadiantePlatform.INSTANCE.modVersion(),
                RadiantePlatform.INSTANCE.loaderName(), nativeFailure);
            return;
        }
        com.g2806.radiante.client.compat.physicsmod.PhysicsModCompat.init();
        com.g2806.radiante.client.compat.vivecraft.VivecraftCompat.init();
        com.g2806.radiante.client.compat.journeymap.JourneyMapCompat.init();
        com.g2806.radiante.client.compat.litematica.LitematicaCompat.init();
        com.g2806.radiante.client.compat.distanthorizons.DistantHorizonsCompat.init();
        com.g2806.radiante.client.compat.controlify.ControlifyCompat.init();
        com.g2806.radiante.client.compat.emfetf.EmfEtfCompat.init();
        DevHooks.register();
        VersionCompat.registerDebugEntries();
        LOGGER.info("Radiante {} running on {} (Bedrock pack converter {})", RadiantePlatform.INSTANCE.modVersion(),
            RadiantePlatform.INSTANCE.loaderName(), com.g2806.radiante.client.bedrock.BedrockPackConverter.converterVersion());
    }

    public static void onEndClientTick(Minecraft minecraft) {
        if (!nativeLoaded) {
            tickWithoutRenderer(minecraft);
            return;
        }
        logNativeErrors();
        if (RadianteRenderer.isActive() && ++ticksSinceIdle >= 20) {
            ticksSinceIdle = 0;
            RendererProxy.idle();
        }
        com.g2806.radiante.client.render.CameraRoll.tick(minecraft);
        com.g2806.radiante.client.gui.ShaderPackTrial.tick(minecraft);

        // The warning has to wait for a screen to exist, so it goes up on the first menu after startup.
        if (!RadianteRenderer.isActive()
            && minecraft.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen title
            && com.g2806.radiante.client.gui.UnsupportedHardwareScreen.shouldShow()) {
            minecraft.gui.setScreen(new com.g2806.radiante.client.gui.UnsupportedHardwareScreen(title));
        }
        com.g2806.radiante.client.photo.PhotoMode.checkWorld(minecraft);
        if (com.g2806.radiante.client.gui.BeforeAfterPreview.hasSession()
            && (!com.g2806.radiante.client.gui.BeforeAfterPreview.matchesLevel(minecraft.level)
                || !RadianteRenderer.isRayTracingEnabled()
                    && !com.g2806.radiante.client.gui.BeforeAfterPreview.offCapturePending())) {
            com.g2806.radiante.client.gui.BeforeAfterPreview.onSessionClose();
        }

        while (RadianteKeys.OPEN_SETTINGS.consumeClick()) {
            if (minecraft.gui.screen() == null && !RadianteKeys.OPEN_SETTINGS.isUnbound()) {
                minecraft.gui.setScreen(new RadianteOptionsScreen(null, minecraft.options));
            }
        }

        while (RadianteKeys.PHOTO_MODE.consumeClick()) {
            if (minecraft.gui.screen() == null && !RadianteKeys.PHOTO_MODE.isUnbound()) {
                if (!com.g2806.radiante.client.gui.PhotoModeScreen.open(minecraft, null)) {
                    sendStatus(minecraft, unavailableMessage());
                }
            }
        }

        while (RadianteKeys.COMPARE.consumeClick()) {
            if (minecraft.gui.screen() == null && !RadianteKeys.COMPARE.isUnbound()) {
                if (RadianteRenderer.isRayTracingEnabled() && minecraft.level != null) {
                    RadianteOptionsScreen settings = new RadianteOptionsScreen(null, minecraft.options);
                    minecraft.gui.setScreen(settings);
                    settings.openCompare();
                } else {
                    sendStatus(minecraft, unavailableMessage());
                }
            }
        }

        while (RadianteKeys.TOGGLE_HELD_LIGHT.consumeClick()) {
            if (minecraft.gui.screen() == null && !RadianteKeys.TOGGLE_HELD_LIGHT.isUnbound()) {
                com.g2806.radiante.client.option.Options.heldItemLight =
                    !com.g2806.radiante.client.option.Options.heldItemLight;
                com.g2806.radiante.client.option.Options.overwriteConfig();
                sendStatus(minecraft, com.g2806.radiante.client.option.Options.heldItemLight
                    ? "message.radiante.held_light_on" : "message.radiante.held_light_off");
            }
        }

        while (RadianteKeys.TOGGLE_RAY_TRACING.consumeClick()) {
            // Unbound by default, and an unbound key still gets "pressed": every mapping without a key shares the
            // unknown key, so a mod that clicks one of its own unbound mappings (ImmersiveMC does) clicked this one
            // too and switched ray tracing on and off by itself.
            if (!RadianteKeys.TOGGLE_RAY_TRACING.isUnbound()) {
                toggleRayTracing(minecraft);
            }
        }

        PhoneStart.tick(minecraft);
        TestWorlds.tick(minecraft);
        com.g2806.radiante.client.gui.BackgroundRebuild.tick(minecraft);
        com.g2806.radiante.client.render.WaterRapids.tick(minecraft);
        com.g2806.radiante.client.render.Fireflies.tick(minecraft);
        com.g2806.radiante.client.render.EntitySnow.tick(minecraft);
        com.g2806.radiante.client.gui.ShaderPackHotReload.tick(minecraft);
        com.g2806.radiante.client.gui.PipelineWarmUp.tick(minecraft);
        com.g2806.radiante.client.gui.PipelineCompile.tick(minecraft);
        com.g2806.radiante.client.compat.distanthorizons.DistantHorizonsCompat.tick();
        com.g2806.radiante.client.compat.iris.IrisCompat.tick(minecraft);
        DevHooks.tick(minecraft);
    }

    /**
     * The client tick when the native renderer could not be loaded: the warning on the first menu and the two key
     * bindings, none of which touches native code.
     */
    private static void tickWithoutRenderer(Minecraft minecraft) {
        if (minecraft.gui.screen() instanceof net.minecraft.client.gui.screens.TitleScreen title
            && com.g2806.radiante.client.gui.UnsupportedHardwareScreen.shouldShow()) {
            minecraft.gui.setScreen(new com.g2806.radiante.client.gui.UnsupportedHardwareScreen(title));
        }
        while (RadianteKeys.OPEN_SETTINGS.consumeClick()) {
            if (minecraft.gui.screen() == null && !RadianteKeys.OPEN_SETTINGS.isUnbound()) {
                minecraft.gui.setScreen(RadianteOptionsScreen.create(null, minecraft.options));
            }
        }
        while (RadianteKeys.PHOTO_MODE.consumeClick()) {
            if (!RadianteKeys.PHOTO_MODE.isUnbound()) {
                sendStatus(minecraft, unavailableMessage());
            }
        }
        while (RadianteKeys.TOGGLE_RAY_TRACING.consumeClick()) {
            if (!RadianteKeys.TOGGLE_RAY_TRACING.isUnbound()) {
                sendStatus(minecraft, unavailableMessage());
            }
        }
        while (RadianteKeys.COMPARE.consumeClick()) {
            if (!RadianteKeys.COMPARE.isUnbound()) {
                sendStatus(minecraft, unavailableMessage());
            }
        }
        DevHooks.tick(minecraft);
    }

    /** True when the native renderer is loaded; loads it first if nothing has tried yet. Never throws. */
    public static boolean isNativeAvailable() {
        ensureNativeLoaded();
        return nativeLoaded;
    }

    /** True when the native renderer is loaded, without trying to load it. */
    public static boolean isNativeLoaded() {
        return nativeLoaded;
    }

    /** UNSUPPORTED_PLATFORM, NATIVE_LOAD_FAILED or SODIUM when the native renderer is not loaded, otherwise null. */
    public static RadianteRenderer.Failure nativeFailure() {
        return nativeFailure;
    }

    private static String unavailableMessage() {
        return nativeFailure == RadianteRenderer.Failure.SODIUM ? "message.radiante.sodium"
            : "message.radiante.ray_tracing_unavailable";
    }

    /** The detected operating system and CPU architecture, such as "Windows 11 (aarch64)". */
    public static String platform() {
        return platform;
    }

    /**
     * Extracts and loads the native renderer. Safe to call repeatedly; the Vulkan backend mixins call
     * it before the instance is created in case the client entrypoint has not run yet. It never throws: on a
     * platform without a build of the renderer, or when the library does not load, the reason is kept for the
     * warning screen and the game goes on with Minecraft's own renderer.
     */
    public static synchronized void ensureNativeLoaded() {
        if (nativeLoaded || nativeAttempted) {
            return;
        }
        nativeAttempted = true;

        String osName = String.valueOf(System.getProperty("os.name"));
        String arch = String.valueOf(System.getProperty("os.arch")).toLowerCase(java.util.Locale.ROOT);
        platform = osName + " (" + arch + ")";
        // Sodium draws the world Radiante traces, so with ray tracing on it only does its own work beside it: measured, no
        // more frames standing still, a fifth fewer in flight and longer stutters. It also takes over what tells of a
        // changed block. One of the two has to step aside, and that is the one whose player can be told why.
        if (com.g2806.radiante.client.compat.OtherMods.has("net.caffeinemc.mods.sodium.client.SodiumClientMod")) {
            nativeFailure = RadianteRenderer.Failure.SODIUM;
            LOGGER.warn("Sodium is installed, and Radiante does not work together with it: ray tracing stays off. Remove "
                + "Sodium (and Iris, which needs it) to use Radiante");
            return;
        }
        // For testing this path on a machine that does run the renderer: -Dradiante.simulateUnsupported=platform|load.
        String simulate = System.getProperty("radiante.simulateUnsupported", "");
        String os = osName.toLowerCase(java.util.Locale.ROOT);
        boolean windows = os.contains("windows");
        boolean x64 = arch.equals("amd64") || arch.equals("x86_64");
        boolean android = AndroidSupport.isAndroid();
        // Only x86-64 builds of the renderer exist, and an experimental one for Android on arm64: Windows on ARM
        // (Snapdragon), macOS and 32-bit Java have none.
        boolean supported = android ? AndroidSupport.hasRenderer(arch) : (windows || os.contains("linux")) && x64;
        if (!supported || simulate.equals("platform")) {
            nativeFailure = RadianteRenderer.Failure.UNSUPPORTED_PLATFORM;
            LOGGER.warn("Radiante's renderer has no build for {}; Minecraft's own renderer is used instead "
                + "(Radiante runs on Windows and Linux, x86-64, and on Android, arm64)", platform);
            return;
        }
        try {
            if (simulate.equals("load")) {
                throw new UnsatisfiedLinkError("simulated by -Dradiante.simulateUnsupported=load");
            }
            loadNatives(windows);
        } catch (RuntimeException | LinkageError e) {
            nativeFailure = RadianteRenderer.Failure.NATIVE_LOAD_FAILED;
            LOGGER.error("Radiante's native renderer could not be loaded on {}; Minecraft's own renderer is used "
                + "instead", platform, e);
        }
    }

    private static void loadNatives(boolean windows) {
        radianceDir = RadiantePlatform.INSTANCE.gameDir().resolve("radiante");
        try {
            Files.createDirectories(radianceDir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        CacheTrim.run(radianceDir);
        CrashLogScrub.run(RadiantePlatform.INSTANCE.gameDir());

        long unpackStart = System.nanoTime();
        loadInstalledNatives();
        removeStaleNatives();
        copyFolder(radianceDir.resolve("shaders"), NATIVE_RESOURCE_ROOT + "/shaders");
        copyFolder(radianceDir.resolve("modules"), "/modules");
        if (windows) {
            copyFile("prismrt.dll");

            // XeSS is Intel's, and not in the jar: a player who wants it puts it here (docs/en/upscalers.md).
            Path xess = radianceDir.resolve("libxess.dll");
            if (Files.exists(xess)) {
                try {
                    System.load(xess.toAbsolutePath().toString());
                } catch (UnsatisfiedLinkError e) {
                    LOGGER.warn("{} could not be loaded; Radiante goes on without XeSS", xess, e);
                }
            }
            System.load(radianceDir.resolve("prismrt.dll").toAbsolutePath().toString());
        } else if (AndroidSupport.isAndroid()) {
            // Neither DLSS nor XeSS exists there.
            copyFile(ANDROID_FOLDER + "/libprismrt.so", radianceDir.resolve("libprismrt.so"));
            System.load(AndroidSupport.loadable(radianceDir.resolve("libprismrt.so")).toString());
        } else {
            // Linux: no XeSS, which is Windows only.
            copyFile(LINUX_FOLDER + "/libprismrt.so", radianceDir.resolve("libprismrt.so"));
            System.load(radianceDir.resolve("libprismrt.so").toAbsolutePath().toString());
        }
        saveInstalledNatives();
        if (unpackedNatives > 0) {
            LOGGER.info("Radiante unpacked {} native libraries in {} ms", unpackedNatives,
                (System.nanoTime() - unpackStart) / 1_000_000L);
        }

        RendererProxy.initFolderPath(radianceDir.toAbsolutePath().toString());
        Pipeline.initFolderPath(radianceDir);
        Options.readOptions();
        // On by default; a missing entry in an older config leaves the renderer's copy of the flag unset otherwise.
        Options.setDebugLogging(Options.debugLogging, false);
        Pipeline.reloadAllModuleEntries();
        // Only now: a failure above leaves the renderer out entirely rather than half set up.
        nativeLoaded = true;
        LOGGER.info("Radiante native renderer loaded from {} (build {})", radianceDir, nativeBuild());
    }

    /** Ray tracing on or off, as the key binding and the settings screen switch it. */
    public static void toggleRayTracing(Minecraft minecraft) {
        if (!RadianteRenderer.isActive()) {
            sendStatus(minecraft, unavailableMessage());
            return;
        }
        Options.rayTracingEnabled = !Options.rayTracingEnabled;
        Options.overwriteConfig();

        // Each renderer keeps its own copy of the world, and only the one in use is kept up to date, so the one
        // being handed the world back has to rebuild it before it can draw anything.
        if (minecraft.level != null) {
            minecraft.levelExtractor.allChanged();
        }

        sendStatus(minecraft, Options.rayTracingEnabled
            ? "message.radiante.ray_tracing_on" : "message.radiante.ray_tracing_off");
    }

    private static int ticksSinceIdle;
    private static String lastNativeError;
    private static int lastNativeErrorRepeats;

    /**
     * The renderer's error lines, into the game log: a player's latest.log is all that comes back with a report, and
     * a renderer that fails every frame would otherwise leave a black world with no reason given. A line repeated
     * frame after frame is written once, with a count when it stops.
     */
    private static void logNativeErrors() {
        if (!nativeLoaded) {
            return;
        }
        String info = RendererProxy.drainNativeInfo();
        if (info != null) {
            for (String line : info.split("\n")) {
                com.g2806.radiante.client.gui.ShaderPackTrial.onNativeLine(line, false);
                if (!line.isBlank()) {
                    LOGGER.info("[native] {}", line);
                }
            }
        }
        String errors = RendererProxy.drainNativeErrors();
        if (errors == null) {
            return;
        }
        for (String line : errors.split("\n")) {
            // Before repeats are folded: a shader pack's compile report is kept whole.
            com.g2806.radiante.client.gui.ShaderPackTrial.onNativeLine(line, true);
            if (line.isBlank()) {
                continue;
            }
            if (line.equals(lastNativeError)) {
                lastNativeErrorRepeats++;
                continue;
            }
            if (lastNativeErrorRepeats > 0) {
                LOGGER.warn("[native] (previous line repeated {} more times)", lastNativeErrorRepeats);
            }
            lastNativeError = line;
            lastNativeErrorRepeats = 0;
            LOGGER.warn("[native] {}", line);
        }
    }

    private static void sendStatus(net.minecraft.client.Minecraft minecraft, String translationKey) {
        if (minecraft.gui != null) {
            minecraft.gui.hud.setOverlayMessage(net.minecraft.network.chat.Component.translatable(translationKey),
                false);
        }
    }

    /** Where the Linux renderer sits inside radiante-native. */
    private static final String LINUX_FOLDER = "linux-x64";
    /** Where the Android renderer sits inside radiante-native. */
    private static final String ANDROID_FOLDER = "android-arm64";

    /** Libraries older builds shipped and this one no longer does. */
    private static final String[] RETIRED_NATIVES = {"libxess_fg.dll", "libxess_dx11.dll"};

    /**
     * DLLs a running client held locked were moved aside as *.old (see writeNative), and nothing ever took them
     * away again; they piled up by the dozen. Whatever is no longer locked goes now, with the retired libraries.
     */
    private static void removeStaleNatives() {
        try (var files = Files.list(radianceDir)) {
            files.filter(file -> file.getFileName().toString().endsWith(".old")).forEach(RadianteClient::tryDelete);
        } catch (IOException ignored) {
            // Nothing to tidy, or the folder is not readable; the copies below report real problems.
        }
        for (String name : RETIRED_NATIVES) {
            tryDelete(radianceDir.resolve(name));
        }
    }

    private static void tryDelete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException stillLocked) {
            // A client still running from it; the next start takes it.
        }
    }

    private static void copyFile(String name) {
        copyFile(name, radianceDir.resolve(name));
    }

    private static void copyFile(String name, Path target) {
        String resource = NATIVE_RESOURCE_ROOT + "/" + name;
        if (RadianteClient.class.getResource(resource) == null) {
            throw new IllegalStateException("Missing bundled native file: " + name);
        }
        unpackNative(name, () -> RadianteClient.class.getResourceAsStream(resource), target);
    }

    // ---- unpacked natives ----

    /** The hash of each native library in a released jar, by its path in radiante-native: "sha256  path" per line. */
    private static final String HASHES = "natives.sha256";
    /** What was unpacked into the game folder before, so unchanged libraries are not unpacked again each start. */
    private static final String INSTALLED_MANIFEST = "natives.installed";

    private static Map<String, String> nativeHashes;
    private static final Map<String, String> installedNatives = new TreeMap<>();
    private static int unpackedNatives;

    private static Map<String, String> nativeHashes() {
        if (nativeHashes == null) {
            nativeHashes = new HashMap<>();
            try (InputStream in = RadianteClient.class.getResourceAsStream(
                NATIVE_RESOURCE_ROOT + "/" + HASHES)) {
                if (in != null) {
                    for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                        int split = line.indexOf("  ");
                        if (split > 0) {
                            nativeHashes.put(line.substring(split + 2).trim(), line.substring(0, split).trim());
                        }
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return nativeHashes;
    }

    /** "sha256 size path" per line, for the files unpacked into the game folder. */
    /** Another for each build of the renderer; the same where there is no list of them (a development run). */
    public static String nativeBuild() {
        return Integer.toHexString(new TreeMap<>(nativeHashes()).hashCode());
    }

    private static void loadInstalledNatives() {
        installedNatives.clear();
        unpackedNatives = 0;
        Path file = radianceDir.resolve(INSTALLED_MANIFEST);
        try {
            if (Files.exists(file)) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String[] parts = line.split(" ", 3);
                    if (parts.length == 3) {
                        installedNatives.put(parts[2], parts[0] + " " + parts[1]);
                    }
                }
            }
        } catch (IOException ignored) {
            // Everything is unpacked again.
        }
    }

    private static void saveInstalledNatives() {
        StringBuilder text = new StringBuilder();
        installedNatives.forEach((path, state) -> text.append(state).append(' ').append(path).append('\n'));
        try {
            Files.writeString(radianceDir.resolve(INSTALLED_MANIFEST), text.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("Could not record the unpacked native libraries; they are unpacked again next start", e);
        }
    }

    /**
     * Unpacks one library, unless the same one (by the hash the build recorded) is already in place. The unpacked file
     * is checked against that hash, so a damaged jar or disk never gets loaded. A development run has no hashes, and
     * copies it at every start.
     */
    private static void unpackNative(String name, Supplier<InputStream> source, Path target) {
        String expected = nativeHashes().get(name);
        if (expected == null) {
            writeNative(source, target);
            return;
        }
        String recorded = installedNatives.get(name);
        try {
            if (recorded != null && Files.exists(target) && recorded.equals(expected + " " + Files.size(target))) {
                return;
            }
            writeNative(source, target);
            unpackedNatives++;
            if (!expected.equals(sha256(target))) {
                throw new IllegalStateException("Unpacked " + name + " does not match the mod's checksum");
            }
            installedNatives.put(name, expected + " " + Files.size(target));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            int n;
            while ((n = in.read(buffer)) > 0) {
                digest.update(buffer, 0, n);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Writes a library into the game folder. A running client keeps its DLLs locked, so a locked one is deleted or
     * moved aside (*.old, tidied next start) to make room for this build's.
     */
    private static void writeNative(Supplier<InputStream> source, Path target) {
        try {
            try (InputStream in = source.get()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                try {
                    Files.deleteIfExists(target);
                    try (InputStream in = source.get()) {
                        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (IOException retry) {
                    try {
                        Files.move(target,
                            target.resolveSibling(target.getFileName() + "." + System.nanoTime() + ".old"));
                        try (InputStream in = source.get()) {
                            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                        }
                    } catch (IOException giveUp) {
                        if (!Files.exists(target)) {
                            throw giveUp;
                        }
                        LOGGER.warn("Could not overwrite {}, using existing copy", target);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Copies a folder of the mod's resources. Folders are found through a file known to be there, not looked up
     * directly: NeoForge serves mod resources from its own file system, which resolves files but not directories.
     */
    private static void copyFolder(Path target, String resourceFolder) {
        // A Linux-only build ships no prismrt.dll, so its libprismrt.so (one folder deeper) serves as the anchor instead.
        URL anchor = null;
        int anchorDepth = 0;
        for (String candidate : new String[] {"/prismrt.dll", "/" + LINUX_FOLDER + "/libprismrt.so",
            "/" + ANDROID_FOLDER + "/libprismrt.so"}) {
            anchor = RadianteClient.class.getResource(NATIVE_RESOURCE_ROOT + candidate);
            if (anchor != null) {
                anchorDepth = candidate.split("/").length;
                break;
            }
        }
        if (anchor == null) {
            throw new IllegalStateException("Missing bundled native renderer (prismrt.dll or " + LINUX_FOLDER
                + "/libprismrt.so)");
        }

        try {
            URI uri = anchor.toURI();
            if ("jar".equals(uri.getScheme())) {
                FileSystem fs;
                boolean created = false;
                try {
                    fs = FileSystems.getFileSystem(uri);
                } catch (FileSystemNotFoundException e) {
                    fs = FileSystems.newFileSystem(uri, Collections.emptyMap());
                    created = true;
                }
                try {
                    copyTree(requireFolder(fs.getPath(resourceFolder), resourceFolder), target);
                } finally {
                    if (created) {
                        fs.close();
                    }
                }
            } else {
                // The anchor sits in radiante-native (or its Linux folder), below the resource root.
                Path resourceRoot = Paths.get(uri);
                for (int i = 0; i < anchorDepth; i++) {
                    resourceRoot = resourceRoot.getParent();
                }
                copyTree(requireFolder(resourceRoot.resolve(resourceFolder.substring(1)), resourceFolder), target);
            }
        } catch (URISyntaxException | IOException e) {
            throw new RuntimeException("Failed to copy resource folder " + resourceFolder, e);
        }
    }

    private static Path requireFolder(Path folder, String resourceFolder) {
        if (!Files.isDirectory(folder)) {
            throw new IllegalStateException("Resource folder not found: " + resourceFolder);
        }
        return folder;
    }

    private static void copyTree(Path source, Path target) throws IOException {
        try (Stream<Path> stream = Files.walk(source)) {
            for (Path file : (Iterable<Path>) stream.filter(Files::isRegularFile)::iterator) {
                String relative = source.relativize(file).toString().replace('\\', '/');
                Path destination = target.resolve(relative);
                Files.createDirectories(destination.getParent());
                try {
                    Files.copy(file, destination, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException e) {
                    // Another instance of the game may still hold these libraries open. An identical copy is
                    // already in place in that case, so refusing to start over it would be worse than using it.
                    if (!Files.exists(destination)) {
                        throw e;
                    }
                    LOGGER.warn("Keeping the existing {}: it is in use and could not be replaced",
                        destination.getFileName());
                }
            }
        }
    }
}
