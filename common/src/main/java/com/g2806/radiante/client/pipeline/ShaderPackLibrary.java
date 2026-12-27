package com.g2806.radiante.client.pipeline;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.option.SettingsFile;
import com.g2806.radiante.platform.RadiantePlatform;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The shader packs a player can choose: the built-in Radiante PT, the other packs that come with Radiante
 * ({@link #BUILT_IN_EXTRAS}), and every pack in {@code radiante/shaderpacks/}, a
 * zip or a folder with {@code configs.json} at its top. Radiante's own folder rather than the game's
 * {@code shaderpacks/}: Iris and OptiFine read that one, and their packs are a different format that would only show
 * up here as broken entries (and ours as broken entries there).
 *
 * <p>What the list shows comes from the pack's manifest in {@code configs.json}: Radiance's {@code "radiance"}
 * object ({@code display_name}), or a {@code "radiante"} object that may also give {@code version}, {@code author},
 * {@code description}, {@code license}, {@code api_version} and {@code icon} (a PNG inside the pack). A
 * {@code pack.png} or {@code icon.png} at the top of the pack is used as the icon when the manifest names none.
 * Only metadata is read here; the renderer loads the pack itself. The manifest's {@code extends},
 * {@code api_version} and {@code requires} are checked here ({@link ShaderPackManifest}), so a pack this Radiante
 * cannot run is listed with the reason instead of failing when chosen.
 */
public final class ShaderPackLibrary {

    /** The folder, relative to Radiante's own ({@code radiante/}). */
    public static final String FOLDER = "shaderpacks";
    private static final String CONFIG = "configs.json";
    /** Icons larger than this are not read: a pack's icon is drawn at 32 pixels. */
    private static final long LARGEST_ICON = 1024 * 1024;
    /** A pack's configs.json and lang files larger than this are not read; Radiante PT's own is under 100 KB. */
    private static final long LARGEST_CONFIG = 8 * 1024 * 1024;

    /**
     * One pack. {@code path} is what the pipeline stores ({@code shaderpacks/<name>}); {@code problem} is the
     * translation key of why the pack cannot be used as it is, with {@code problemDetail} as its argument (null when
     * nothing is wrong that can be seen without loading it).
     */
    public record Entry(String path, String fileName, String displayName, String version, String author,
                        String description, String license, String apiVersion, byte[] icon, String problem,
                        String problemDetail, boolean builtIn, boolean ownDenoiser, ShaderPackInfo info) {
    }

    /** The page a pack may bring about itself, and how large it and a picture on it may be. */
    private static final String ABOUT = "about";
    private static final long LARGEST_ABOUT = 64 * 1024;
    private static final long LARGEST_PICTURE = 4 * 1024 * 1024;

    /**
     * The packs besides Radiante PT that come with Radiante, as the pipeline stores them: the native build zips them
     * from {@code examples/shaderpacks/} next to radiante-pt.zip (PRISM_BUILT_IN_EXTENDING_PACKS), and the mod
     * copies them out with it at every start, so they cannot be deleted or left stale. They extend radiante-pt and
     * are otherwise ordinary packs: their own settings page, presets and settings file.
     */
    public static final List<String> BUILT_IN_EXTRAS = List.of("shaders/world/ray_tracing/pixelated-lighting.zip");

    /** Marks a pack being tried, so a crash while it runs does not bring the game back into it (see below). */
    private static final String TRIAL_MARKER = ".trying";
    /** The pack whose trial a crash ended last session, until the shader pack screen has said so; else null. */
    private static String crashedTrial;

    private ShaderPackLibrary() {
    }

    /**
     * Notes that a pack is being tried (or, with null, that the trial ended). A pack can compile and still take the
     * GPU down with its first frames (Radiance's Vanilla PT reads chunk geometry in a layout the renderer no longer
     * writes, and the device is lost): the pipeline file already names it then, and every start would crash again.
     */
    public static void markTrial(String path) {
        Path folder = folder();
        if (folder == null) {
            return;
        }
        try {
            if (path == null) {
                Files.deleteIfExists(folder.resolve(TRIAL_MARKER));
            } else {
                Files.writeString(folder.resolve(TRIAL_MARKER), path, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            RadianteClient.LOGGER.warn("Could not mark the shader pack being tried", e);
        }
    }

    /**
     * At startup, before the pipeline file is read: a trial marker left behind means the game ended while that pack
     * was being tried, so the pipeline file is pointed back at the built-in pack.
     */
    public static void recoverFromCrashedTrial(Path radianteFolder, Path pipelineFile) {
        Path marker = radianteFolder.resolve(FOLDER).resolve(TRIAL_MARKER);
        if (!Files.isRegularFile(marker)) {
            return;
        }
        try {
            String path = Files.readString(marker, StandardCharsets.UTF_8).trim();
            Files.delete(marker);
            if (path.isEmpty() || pipelineFile == null || !Files.isRegularFile(pipelineFile)) {
                return;
            }
            String stored = Files.readString(pipelineFile, StandardCharsets.UTF_8);
            String builtIn = PipelineShaderPack.builtInShaderPackPath();
            String moved = stored.replace("value: " + path, "value: " + builtIn)
                .replace("value: '" + path + "'", "value: " + builtIn)
                .replace("value: \"" + path + "\"", "value: " + builtIn);
            if (!moved.equals(stored)) {
                SettingsFile.write(pipelineFile, moved);
                crashedTrial = path;
                RadianteClient.LOGGER.warn("The game ended while shader pack {} was being tried; using the built-in "
                    + "pack", path);
            }
        } catch (IOException | RuntimeException e) {
            RadianteClient.LOGGER.warn("Could not undo the shader pack being tried when the game ended", e);
        }
    }

    /** The pack a crash ended the trial of last session, once; null when there was none. */
    public static String takeCrashedTrial() {
        String path = crashedTrial;
        crashedTrial = null;
        return path;
    }

    /** The folder packs are put in, made when missing; null before the mod's folder is known. */
    public static Path folder() {
        if (RadianteClient.radianceDir == null) {
            return null;
        }
        Path folder = RadianteClient.radianceDir.resolve(FOLDER);
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            RadianteClient.LOGGER.warn("Could not create the shader pack folder {}", folder, e);
        }
        return folder;
    }

    /**
     * The built-in packs first (Radiante PT, then the others that come with Radiante), then the folder's packs by
     * name. Reads every pack's manifest: call it sparingly.
     */
    public static List<Entry> scan() {
        List<Entry> entries = new ArrayList<>();
        entries.add(builtIn());
        for (String extra : BUILT_IN_EXTRAS) {
            Entry entry = builtInExtra(extra);
            if (entry != null) {
                entries.add(entry);
            }
        }
        Path folder = folder();
        if (folder == null || !Files.isDirectory(folder)) {
            return entries;
        }
        List<Entry> found = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder)) {
            for (Path candidate : stream) {
                String name = candidate.getFileName().toString();
                boolean zip = Files.isRegularFile(candidate) && name.toLowerCase(Locale.ROOT).endsWith(".zip");
                if (!zip && !Files.isDirectory(candidate)) {
                    continue; // The packs' settings files (<pack>.txt) and anything else lying there.
                }
                found.add(read(candidate, FOLDER + "/" + name, false));
            }
        } catch (IOException e) {
            RadianteClient.LOGGER.warn("Could not list the shader pack folder {}", folder, e);
        }
        found.sort(Comparator.comparing(entry -> entry.fileName().toLowerCase(Locale.ROOT)));
        entries.addAll(found);
        return entries;
    }

    /** The built-in pack, read from where the native library installed it. */
    public static Entry builtIn() {
        String stored = PipelineShaderPack.builtInShaderPackPath();
        Path zip = RadianteClient.radianceDir == null ? null : RadianteClient.radianceDir.resolve(stored);
        if (zip != null && Files.isRegularFile(zip)) {
            Entry read = read(zip, stored, true);
            return new Entry(read.path(), read.fileName(), read.displayName(), read.version(), "Radiante",
                read.description(), read.license() != null ? read.license() : "GPL-3.0", read.apiVersion(),
                read.icon(), read.problem(), read.problemDetail(), true, read.ownDenoiser(), read.info());
        }
        return new Entry(stored, "radiante-pt.zip", "Radiante PT", null, "Radiante", null, "GPL-3.0", null, null,
            null, null, true, false, ShaderPackInfo.NONE);
    }

    /** One of {@link #BUILT_IN_EXTRAS}, read from where the native library installed it; null when it is missing. */
    private static Entry builtInExtra(String stored) {
        Path zip = RadianteClient.radianceDir == null ? null : RadianteClient.radianceDir.resolve(stored);
        return zip != null && Files.isRegularFile(zip) ? read(zip, stored, true) : null;
    }

    /** Whether a stored path names a pack that comes with Radiante: Radiante PT or one of {@link #BUILT_IN_EXTRAS}. */
    public static boolean isBuiltIn(String stored) {
        if (samePack(stored, PipelineShaderPack.builtInShaderPackPath())) {
            return true;
        }
        for (String extra : BUILT_IN_EXTRAS) {
            if (samePack(stored, extra)) {
                return true;
            }
        }
        return false;
    }

    /** Whether two stored paths name the same pack (the built-in one may be stored as an empty path too). */
    public static boolean samePack(String a, String b) {
        String left = a == null || a.isBlank() ? PipelineShaderPack.builtInShaderPackPath() : a.replace('\\', '/');
        String right = b == null || b.isBlank() ? PipelineShaderPack.builtInShaderPackPath() : b.replace('\\', '/');
        return left.equals(right);
    }

    /** The settings page of a pack, with the file times it was read at; see {@link #settings}. */
    private record CachedSettings(String path, long packTime, long baseTime, ShaderPackSettings settings,
                                  long checkedAt) {
    }

    private static CachedSettings cachedSettings;

    /**
     * What the pack at a stored path says about its settings page ({@link ShaderPackSettings}); {@code NONE} for the
     * built-in pack and for a pack that cannot be read. Read again only when the pack or Radiante PT changes on disk:
     * the settings screen asks several times a frame.
     */
    public static synchronized ShaderPackSettings settings(String stored) {
        if (stored == null || RadianteClient.radianceDir == null || samePack(stored, PipelineShaderPack.builtInShaderPackPath())) {
            return ShaderPackSettings.NONE;
        }
        // The settings screen asks several times a frame: the files are looked at again at most once a second.
        long now = System.currentTimeMillis();
        CachedSettings cached = cachedSettings;
        if (cached != null && cached.path().equals(stored) && now - cached.checkedAt() < 1000L) {
            return cached.settings();
        }
        Path pack = resolve(stored);
        Path base = RadianteClient.radianceDir.resolve(PipelineShaderPack.builtInShaderPackPath());
        long packTime = modified(Files.isDirectory(pack) ? pack.resolve(CONFIG) : pack);
        long baseTime = modified(base);
        if (cached != null && cached.path().equals(stored) && cached.packTime() == packTime
            && cached.baseTime() == baseTime) {
            cachedSettings = new CachedSettings(stored, packTime, baseTime, cached.settings(), now);
            return cached.settings();
        }
        ShaderPackSettings settings = ShaderPackSettings.NONE;
        try {
            JsonObject root = readConfig(pack);
            if (root != null) {
                settings = ShaderPackSettings.parse(root, attributeNames(readConfig(base)));
                for (String warning : settings.warnings()) {
                    RadianteClient.LOGGER.warn("Shader pack {}: {}", stored, warning);
                }
            }
        } catch (IOException | RuntimeException e) {
            RadianteClient.LOGGER.warn("Shader pack {}: its settings page could not be read", stored, e);
        }
        cachedSettings = new CachedSettings(stored, packTime, baseTime, settings, now);
        return settings;
    }

    /**
     * The page a pack brings about itself: {@code about.md}, or {@code about.<language>.md} ("about.es_es.md") in the
     * game's language where there is one. Null without any.
     */
    public static String about(String stored, String language) {
        for (String name : language == null ? List.of(ABOUT + ".md")
            : List.of(ABOUT + "." + language.toLowerCase(Locale.ROOT) + ".md", ABOUT + ".md")) {
            byte[] page = file(stored, name, LARGEST_ABOUT);
            if (page != null) {
                return new String(page, StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    /** A picture a pack's page names, by its path in the pack; null when it is not there or too large. */
    public static byte[] picture(String stored, String path) {
        return path == null || !path.toLowerCase(Locale.ROOT).endsWith(".png") ? null
            : file(stored, path.startsWith("./") ? path.substring(2) : path, LARGEST_PICTURE);
    }

    private static byte[] file(String stored, String name, long largest) {
        if (stored == null || RadianteClient.radianceDir == null) {
            return null;
        }
        try (PackFiles files = PackFiles.open(resolve(stored))) {
            return files.read(name, largest);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** One pack's list entry (name, icon...) by its stored path; null before the mod's folder is known. */
    public static Entry entry(String stored) {
        if (stored == null || RadianteClient.radianceDir == null) {
            return null;
        }
        return samePack(stored, PipelineShaderPack.builtInShaderPackPath()) ? builtIn()
            : read(resolve(stored), stored, isBuiltIn(stored));
    }

    private static Path resolve(String stored) {
        Path path = Path.of(stored);
        return (path.isAbsolute() ? path : RadianteClient.radianceDir.resolve(path)).toAbsolutePath().normalize();
    }

    private static long modified(Path file) {
        try {
            return Files.getLastModifiedTime(file).toMillis();
        } catch (IOException | RuntimeException e) {
            return -1L;
        }
    }

    /** A pack's own {@code configs.json}, zipped or in a folder; null when it has none or it is not an object. */
    private static JsonObject readConfig(Path pack) throws IOException {
        if (pack == null || !Files.exists(pack)) {
            return null;
        }
        try (PackFiles files = PackFiles.open(pack)) {
            byte[] config = files.read(CONFIG);
            if (config == null) {
                return null;
            }
            JsonElement parsed = JsonParser.parseString(new String(config, StandardCharsets.UTF_8));
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        }
    }

    /**
     * Whether the pack at a stored path has a frame for Radiante Flux: one of its own ({@code ray_query}), or Radiante
     * PT's, which a pack that extends it gets. Not where such a pack replaces files that only the path tracer reads: in
     * Flux it would do nothing, without a word, so Radiante PT draws it unless it says it is written for both. True for a
     * pack that cannot be read, as the renderer then uses its own.
     */
    static boolean hasFluxFrame(String stored) {
        if (isBuiltIn(stored) || RadianteClient.radianceDir == null) {
            return true;
        }
        try {
            Path pack = resolve(stored);
            JsonObject root = readConfig(pack);
            JsonObject manifest = object(root, object(root, "radiante") != null ? "radiante" : "radiance");
            if (root == null || root.has("ray_query") || ShaderPackManifest.writtenForFlux(manifest)) {
                return true;
            }
            return manifest != null && manifest.has("extends") && !replacesPathTracer(pack);
        } catch (IOException | RuntimeException e) {
            return true;
        }
    }

    /** Whether a pack brings files of the path tracer proper, which Flux does not read. */
    static boolean replacesPathTracer(Path pack) throws IOException {
        try (PackFiles files = PackFiles.open(pack)) {
            return files.any(4, ShaderPackLibrary::pathTracerFile);
        }
    }

    /** By the folders they are in: the hooks are both tracers', and a pack's own passes and folders run with either. */
    static boolean pathTracerFile(String name) {
        String file = name.toLowerCase(Locale.ROOT);
        return !file.endsWith("/") && (file.startsWith("pt/")
            || file.startsWith("world/") && !file.startsWith("world/phone/") && !file.startsWith("world/upscaler/"));
    }

    /** The names of the attributes a {@code configs.json} declares. */
    private static java.util.Set<String> attributeNames(JsonObject root) {
        java.util.Set<String> names = new java.util.HashSet<>();
        JsonElement attributes = root == null ? null : root.get("attributes");
        if (attributes != null && attributes.isJsonArray()) {
            for (JsonElement attribute : attributes.getAsJsonArray()) {
                if (attribute.isJsonObject()) {
                    String name = text(attribute.getAsJsonObject(), "name");
                    if (name != null) {
                        names.add(name);
                    }
                }
            }
        }
        return names;
    }

    private static Entry read(Path pack, String stored, boolean builtIn) {
        String fileName = pack.getFileName().toString();
        String fallbackName = fileName.toLowerCase(Locale.ROOT).endsWith(".zip")
            ? fileName.substring(0, fileName.length() - 4) : fileName;
        try (PackFiles files = PackFiles.open(pack)) {
            byte[] config = files.read(CONFIG);
            if (config == null) {
                String nested = files.nestedConfigFolder();
                // An Iris or OptiFine pack put in Radiante's folder: said as such, since "not a Radiante pack" leaves
                // the player wondering what is wrong with a pack that works elsewhere.
                String problem = nested != null ? "screen.radiante.shader_packs.problem.nested"
                    : files.rasterShaderPack() ? "screen.radiante.shader_packs.problem.iris"
                    : "screen.radiante.shader_packs.problem.no_config";
                return new Entry(stored, fileName, fallbackName, null, null, null, null, null, null, problem, nested,
                    builtIn, false, ShaderPackInfo.NONE);
            }
            JsonObject root;
            try {
                JsonElement parsed = JsonParser.parseString(new String(config, StandardCharsets.UTF_8));
                if (!parsed.isJsonObject()) {
                    throw new IllegalStateException("the top of configs.json is not an object");
                }
                root = parsed.getAsJsonObject();
            } catch (RuntimeException e) {
                return new Entry(stored, fileName, fallbackName, null, null, null, null, null, null,
                    "screen.radiante.shader_packs.problem.bad_config", e.getMessage(), builtIn, false,
                    ShaderPackInfo.NONE);
            }
            JsonObject manifest = object(root, "radiante");
            if (manifest == null) {
                manifest = object(root, "radiance");
            }
            String displayName = text(manifest, "display_name");
            String iconPath = text(manifest, "icon");
            byte[] icon = files.readSmall(iconPath != null ? iconPath : "pack.png");
            if (icon == null && iconPath == null) {
                icon = files.readSmall("icon.png");
            }
            ShaderPackInfo info = ShaderPackInfo.parse(manifest);
            // A pack that extends radiante-pt holds only what it changes: the passes may all be the base's.
            String problem = root.has("passes") || (manifest != null && manifest.has("extends")) ? null
                : "screen.radiante.shader_packs.problem.no_passes";
            String problemDetail = null;
            ShaderPackManifest.Problem manifestProblem =
                builtIn ? null : ShaderPackManifest.check(manifest, RadiantePlatform.INSTANCE.modVersion());
            if (problem == null && manifestProblem != null) {
                problem = manifestProblem.key();
                problemDetail = manifestProblem.detail();
            }
            return new Entry(stored, fileName, displayName != null && !displayName.isBlank() ? displayName : fallbackName,
                text(manifest, "version"), info.authorNames(), text(manifest, "description"), text(manifest, "license"),
                text(manifest, "api_version"), icon, problem, problemDetail, builtIn,
                ShaderPackManifest.ownDenoiser(manifest), info);
        } catch (IOException | RuntimeException e) {
            return new Entry(stored, fileName, fallbackName, null, null, null, null, null, null,
                "screen.radiante.shader_packs.problem.unreadable", e.getMessage(), builtIn, false, ShaderPackInfo.NONE);
        }
    }

    private static JsonObject object(JsonObject root, String key) {
        JsonElement value = root == null ? null : root.get(key);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
    }

    private static String text(JsonObject object, String key) {
        JsonElement value = object == null ? null : object.get(key);
        if (value == null || value.isJsonNull()) {
            return null;
        }
        return value.isJsonPrimitive() ? value.getAsString() : null;
    }

    /** The files of a pack, zipped or in a folder, read without unpacking anything. */
    private static final class PackFiles implements AutoCloseable {
        private final Path folder;
        private final ZipFile zipFile;

        private PackFiles(Path folder, ZipFile zipFile) {
            this.folder = folder;
            this.zipFile = zipFile;
        }

        static PackFiles open(Path pack) throws IOException {
            return Files.isDirectory(pack) ? new PackFiles(pack, null) : new PackFiles(null, new ZipFile(pack.toFile()));
        }

        byte[] read(String name) throws IOException {
            return read(name, LARGEST_CONFIG);
        }

        /** A file of at most {@link #LARGEST_ICON} bytes, or null; never throws for a missing or odd one. */
        byte[] readSmall(String name) {
            try {
                return read(name, LARGEST_ICON);
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }

        private byte[] read(String name, long largest) throws IOException {
            if (name == null || name.isBlank() || name.contains("..")) {
                return null;
            }
            if (this.zipFile != null) {
                ZipEntry entry = this.zipFile.getEntry(name);
                if (entry == null || entry.isDirectory() || entry.getSize() > largest) {
                    return null;
                }
                // Bounded by what actually comes out, not by the size the entry's header claims: a zip can lie
                // about it, and a few kilobytes of compressed data can inflate to gigabytes.
                try (InputStream in = this.zipFile.getInputStream(entry)) {
                    byte[] bytes = in.readNBytes((int) Math.min(largest + 1, Integer.MAX_VALUE - 8));
                    return bytes.length > largest ? null : bytes;
                }
            }
            Path file = this.folder.resolve(name).normalize();
            if (!file.startsWith(this.folder) || !Files.isRegularFile(file) || Files.size(file) > largest) {
                return null;
            }
            return Files.readAllBytes(file);
        }

        /** The one folder a misplaced configs.json sits in ("Pack-main/"), as GitHub's zips wrap a repository. */
        String nestedConfigFolder() throws IOException {
            if (this.zipFile != null) {
                Enumeration<? extends ZipEntry> entries = this.zipFile.entries();
                while (entries.hasMoreElements()) {
                    String name = entries.nextElement().getName();
                    int slash = name.indexOf('/');
                    if (slash > 0 && name.equals(name.substring(0, slash + 1) + CONFIG)) {
                        return name.substring(0, slash);
                    }
                }
                return null;
            }
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(this.folder)) {
                for (Path child : stream) {
                    if (Files.isDirectory(child) && Files.isRegularFile(child.resolve(CONFIG))) {
                        return child.getFileName().toString();
                    }
                }
            }
            return null;
        }

        /**
         * Whether this is an Iris or OptiFine pack: a {@code shaders/} folder, at the top or under the one folder a zip
         * wraps it in, holding their program files ({@code .fsh}, {@code .vsh}...) or {@code shaders.properties}.
         */
        boolean rasterShaderPack() throws IOException {
            return any(3, PackFiles::rasterShaderFile);
        }

        /** Whether a file no deeper than this in the pack has such a name, with slashes and from the pack's own folder. */
        boolean any(int depth, java.util.function.Predicate<String> wanted) throws IOException {
            if (this.zipFile != null) {
                Enumeration<? extends ZipEntry> entries = this.zipFile.entries();
                while (entries.hasMoreElements()) {
                    if (wanted.test(entries.nextElement().getName())) {
                        return true;
                    }
                }
                return false;
            }
            try (var stream = Files.walk(this.folder, depth)) {
                return stream.anyMatch(file -> Files.isRegularFile(file)
                    && wanted.test(this.folder.relativize(file).toString().replace('\\', '/')));
            }
        }

        private static boolean rasterShaderFile(String name) {
            String lower = name.toLowerCase(Locale.ROOT);
            int at = lower.startsWith("shaders/") ? 0 : lower.indexOf("/shaders/");
            if (at < 0 || (at > 0 && lower.substring(0, at).contains("/"))) {
                return false;
            }
            String file = lower.substring(lower.indexOf("shaders/", at) + "shaders/".length());
            return file.equals("shaders.properties") || (!file.contains("/") && (file.endsWith(".fsh")
                || file.endsWith(".vsh") || file.endsWith(".gsh") || file.endsWith(".csh")));
        }

        @Override
        public void close() throws IOException {
            if (this.zipFile != null) {
                this.zipFile.close();
            }
        }
    }
}
