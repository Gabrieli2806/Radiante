package com.g2806.radiante.client.download;

import com.g2806.radiante.client.RadianteClient;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.jspecify.annotations.Nullable;

/**
 * NVIDIA DLSS and Intel XeSS are not in the jar: they are most of its size and only some players can use them. The
 * player downloads them here, from NVIDIA's and Intel's own repositories at a fixed version, each file checked
 * against the hash it was tested with. They are started in the running game ({@link #enableNow}): the Vulkan device is
 * made with what DLSS needs whether it is there or not, and often has what XeSS needs. FSR is built into the renderer
 * and always there.
 */
public final class UpscalerDownloads {

    private static final String DLSS_BASE = "https://raw.githubusercontent.com/NVIDIA/DLSS/v310.9.16/lib/";
    private static final String XESS_ZIP = "https://github.com/intel/xess/releases/download/v3.0.2/XeSS_SDK_3.0.2.zip";
    /** Choices remembered between starts: declined prompts and files to delete once nothing holds them. */
    private static final String STATE_FILE = "downloads.properties";

    /** One file of a component: where it comes from, where it goes in the radiante folder, and its hash. */
    private record Part(String url, @Nullable String zipEntry, String target, String sha256, long size) {
    }

    public enum Component {
        DLSS("dlss", "310.9.16", 115_000_000L),
        XESS("xess", "3.0.2", 73_000_000L);

        public final String id;
        /** The version this build downloads; an installed copy of another size is an older (or newer) one. */
        public final String version;
        /** Roughly what the download weighs, for the prompt. */
        public final long downloadBytes;

        Component(String id, String version, long downloadBytes) {
            this.id = id;
            this.version = version;
            this.downloadBytes = downloadBytes;
        }

        List<Part> parts() {
            boolean windows = isWindows();
            return switch (this) {
                case DLSS -> windows ? List.of(
                    new Part(DLSS_BASE + "Windows_x86_64/rel/nvngx_dlss.dll", null, "dlss/nvngx_dlss.dll",
                        "d00b5b0ab29c3ca101b70c3a5ecb3a01b7ef33766a3383a28a18623083e6123e", 58_956_912L),
                    new Part(DLSS_BASE + "Windows_x86_64/rel/nvngx_dlssd.dll", null, "dlss/nvngx_dlssd.dll",
                        "b49435ae346f227feafe7bbe937d88277ea0ee7323975ec06488f377fdb46cee", 48_343_664L),
                    new Part(DLSS_BASE + "Windows_x86_64/rel/nvngx_dlssg.dll", null, "dlss/nvngx_dlssg.dll",
                        "8d59d49b36410dd6b62fef2503a5871d347415bd85d943fa0848563a95dd50c7", 7_506_544L))
                    : List.of(
                    new Part(DLSS_BASE + "Linux_x86_64/rel/libnvidia-ngx-dlss.so.310.9.16", null,
                        "dlss/libnvidia-ngx-dlss.so.310.9.16",
                        "30982c937afed85c96b8d313323de9a650a2eec6de1bb0f714b21750f4ce98f6", 59_481_944L),
                    new Part(DLSS_BASE + "Linux_x86_64/rel/libnvidia-ngx-dlssd.so.310.9.16", null,
                        "dlss/libnvidia-ngx-dlssd.so.310.9.16",
                        "a5d59de18841f15779039dda567a15dd723ba737915f489271fdb5f109fbfb96", 48_238_232L),
                    new Part(DLSS_BASE + "Linux_x86_64/rel/libnvidia-ngx-dlssg.so.310.9.16", null,
                        "dlss/libnvidia-ngx-dlssg.so.310.9.16",
                        "574839cae01c835de4d5845c36ca9cf75361f8160bd52397142c36a24e29e6f7", 7_391_232L));
                // XeSS's Vulkan runtime only exists for Windows.
                case XESS -> windows ? List.of(
                    new Part(XESS_ZIP, "bin/libxess.dll", "libxess.dll",
                        "251659dd84a3e84de67c886a4186e01f3eca49b00641906fe38bb6b807e5d5b7", 77_795_704L))
                    : List.of();
            };
        }

        /** Whether it can be used on this system at all. */
        public boolean offeredHere() {
            return !parts().isEmpty();
        }
    }

    /** What a download is doing, for the progress screen. Read from the render thread, written by the worker. */
    public static final class Progress {
        public volatile long done;
        public volatile long total;
        /** Over, one way or another: with {@link #error} set, or cancelled, nothing was installed. */
        public volatile boolean finished;
        public volatile @Nullable String error;
        /** The files wait beside older ones that are loaded, and go in at the next start. */
        public volatile boolean staged;
        private volatile boolean cancelled;
        private volatile @Nullable Thread worker;

        public float fraction() {
            long t = this.total;
            return t <= 0 ? 0.0f : Math.min(1.0f, (float) this.done / t);
        }
    }

    private static final Properties state = new Properties();
    private static boolean stateLoaded;
    private static @Nullable Progress running;
    private static @Nullable Component runningComponent;

    private UpscalerDownloads() {
    }

    private static boolean isWindows() {
        return System.getProperty("os.name").toLowerCase().contains("windows");
    }

    private static Path dir() {
        return RadianteClient.radianceDir;
    }

    /**
     * True when every file of the component is there, of whatever version: one installed earlier, or by a build that
     * pinned another, is still installed and is never offered again as a download.
     */
    public static boolean isInstalled(Component component) {
        List<Part> parts = component.parts();
        if (parts.isEmpty() || isPendingDelete(component)) {
            return false;
        }
        for (Part part : parts) {
            Path file = dir().resolve(part.target());
            try {
                if (!Files.exists(file) || Files.size(file) <= 0) {
                    return false;
                }
            } catch (IOException e) {
                return false;
            }
        }
        return true;
    }

    /** True when it is installed but a file is not the size of the version this build downloads: an update exists. */
    public static boolean isOutdated(Component component) {
        if (!isInstalled(component)) {
            return false;
        }
        for (Part part : component.parts()) {
            try {
                if (Files.size(dir().resolve(part.target())) != part.size()) {
                    return true;
                }
            } catch (IOException e) {
                return false;
            }
        }
        return false;
    }

    /**
     * True when DLSS works without having been downloaded: newer NVIDIA drivers bring Ray Reconstruction and frame
     * generation themselves, and NGX finds them there. The download is then only a newer version of them, and plain
     * upscaling, which the driver does not bring.
     */
    public static boolean isFromDriver(Component component) {
        return component == Component.DLSS && !isInstalled(component)
            && com.g2806.radiante.client.pipeline.Pipeline.isPresetAvailable(
                com.g2806.radiante.client.pipeline.Presets.RT_DLSSRR.key);
    }

    private static @Nullable String driverVersion;

    /** The version of the DLSS that came with the graphics driver, or an empty text without one. */
    public static String driverVersion() {
        // Not kept while there is none: the library that tells is loaded as DLSS starts.
        if (driverVersion == null || driverVersion.isEmpty()) {
            driverVersion = com.g2806.radiante.client.render.RadianteRenderer.isNvidiaGpu()
                ? com.g2806.radiante.client.pipeline.Pipeline.driverDlssVersion() : "";
        }
        return driverVersion;
    }

    /** Whether there is a DLSS of the driver's to choose, whichever is in use now. */
    public static boolean driverHasDlss() {
        return !driverVersion().isEmpty() || isFromDriver(Component.DLSS);
    }

    /**
     * Whether the player wants the driver's DLSS rather than the downloaded one. Without a choice the downloaded one is
     * used once it is there: whoever downloaded it, before there was a choice too, wanted it.
     */
    public static boolean prefersDriver() {
        String source = state().getProperty("dlss.source");
        return source == null ? !isInstalled(Component.DLSS) : source.equals("driver");
    }

    /** From the next start on. */
    public static void setPrefersDriver(boolean driver) {
        state().setProperty("dlss.source", driver ? "driver" : "downloaded");
        saveState();
    }

    /** Whether the downloaded files of a component are those in use, or will be from the next start on. */
    public static boolean usesDownload(Component component) {
        return isInstalled(component) && !(component == Component.DLSS && prefersDriver() && driverHasDlss());
    }

    private static boolean offered;

    /**
     * True when the player deleted it: a development build ships DLSS and XeSS in its resources and would otherwise
     * put them straight back on the next start.
     */
    public static boolean isRemovedByPlayer(Component component) {
        return Boolean.parseBoolean(state().getProperty(component.id + ".removed", "false"));
    }

    /**
     * The upscaler to offer on the first menu of this session, if any: DLSS on NVIDIA GPUs, XeSS on Intel ones,
     * unless it is there already, the driver brings it or the player said not to ask. Other GPUs have FSR, which is built in.
     */
    public static @Nullable Component offerOnStartup(boolean nvidia, boolean intel) {
        if (offered) {
            return null;
        }
        offered = true;
        Component wanted = nvidia ? Component.DLSS : intel ? Component.XESS : null;
        if (wanted == null || !wanted.offeredHere() || isInstalled(wanted) || isDeclined(wanted)) {
            return null;
        }
        if (isFromDriver(wanted)) {
            RadianteClient.LOGGER.info("DLSS comes with the graphics driver; nothing to download");
            return null;
        }
        return wanted;
    }

    private static boolean updateOffered;

    /**
     * An installed upscaler that this build has a newer version of, to offer on the first menu: once per session, and
     * not again for a version the player skipped. Nothing is offered for one that is up to date or not installed.
     */
    public static @Nullable Component updateOnStartup() {
        if (updateOffered) {
            return null;
        }
        updateOffered = true;
        for (Component component : Component.values()) {
            if (isOutdated(component) && usesDownload(component) && !component.version.equals(state().getProperty(component.id + ".update_skipped"))) {
                return component;
            }
        }
        return null;
    }

    /** The player does not want this version of the component: asked again only when a newer one comes. */
    public static void skipUpdate(Component component) {
        state().setProperty(component.id + ".update_skipped", component.version);
        saveState();
    }

    private static boolean switchOffered;

    /**
     * An upscaler installed before this start that the player has not been asked about yet: the first menu offers to
     * switch the pipeline to it. Asked once per session at most.
     */
    public static @Nullable Component switchOfferOnStartup() {
        if (switchOffered) {
            return null;
        }
        switchOffered = true;
        for (Component component : Component.values()) {
            if (Boolean.parseBoolean(state().getProperty(component.id + ".switch", "false"))) {
                if (isInstalled(component)) {
                    return component;
                }
                clearSwitchOffer(component);
            }
        }
        return null;
    }

    public static void clearSwitchOffer(Component component) {
        state().remove(component.id + ".switch");
        saveState();
    }

    // ---- remembered choices ----

    private static synchronized Properties state() {
        if (!stateLoaded) {
            stateLoaded = true;
            Path file = dir().resolve(STATE_FILE);
            if (Files.exists(file)) {
                try (InputStream in = Files.newInputStream(file)) {
                    state.load(in);
                } catch (IOException ignored) {
                    // Defaults: nothing declined, nothing to delete.
                }
            }
        }
        return state;
    }

    private static synchronized void saveState() {
        try (OutputStream out = Files.newOutputStream(dir().resolve(STATE_FILE))) {
            state().store(out, "Radiante upscaler downloads");
        } catch (IOException e) {
            RadianteClient.LOGGER.warn("Could not save the upscaler download choices", e);
        }
    }

    public static boolean isDeclined(Component component) {
        return Boolean.parseBoolean(state().getProperty(component.id + ".declined", "false"));
    }

    public static void setDeclined(Component component, boolean declined) {
        state().setProperty(component.id + ".declined", Boolean.toString(declined));
        saveState();
    }

    private static boolean isPendingDelete(Component component) {
        return Boolean.parseBoolean(state().getProperty(component.id + ".delete", "false"));
    }

    // ---- deleting ----

    /** Deleted since the game started. */
    private static final java.util.Set<Component> deletedNow = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * Removes a component. The running game may hold its libraries open (always on Windows once they are loaded),
     * so what cannot go now is deleted at the next start, before anything loads it.
     */
    public static void delete(Component component) {
        boolean all = true;
        for (Part part : component.parts()) {
            try {
                Files.deleteIfExists(dir().resolve(part.target()));
            } catch (IOException inUse) {
                all = false;
            }
        }
        state().setProperty(component.id + ".delete", Boolean.toString(!all));
        state().setProperty(component.id + ".removed", "true");
        if (component == Component.DLSS) {
            state().remove("dlss.source");
        }
        if (component != Component.DLSS || !driverHasDlss()) {
            deletedNow.add(component);
        }
        state().setProperty(component.id + ".declined", "true");
        saveState();
    }

    /** At start, before the libraries are loaded: finishes deletions the last session could not. */
    public static void applyPendingDeletes() {
        boolean changed = false;
        for (Component component : Component.values()) {
            if (!isPendingDelete(component)) {
                continue;
            }
            for (Part part : component.parts()) {
                try {
                    Files.deleteIfExists(dir().resolve(part.target()));
                } catch (IOException ignored) {
                    // Another client still running from it; next start.
                }
            }
            state().setProperty(component.id + ".delete", "false");
            changed = true;
        }
        if (changed) {
            saveState();
        }
    }

    /**
     * At start, before the libraries are loaded: puts in place the files of an update that was downloaded while the
     * old ones were loaded (Windows will not replace a library in use). They were already checked against their hash.
     */
    public static void applyStagedUpdates() {
        for (Component component : Component.values()) {
            for (Part part : component.parts()) {
                Path target = dir().resolve(part.target());
                Path staged = target.resolveSibling(target.getFileName() + ".download");
                try {
                    if (Files.exists(staged) && Files.size(staged) == part.size()) {
                        Files.move(staged, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (IOException ignored) {
                    // Another client still running from it; next start.
                }
            }
        }
    }

    // ---- downloading ----

    public static synchronized @Nullable Progress running(Component component) {
        return component == runningComponent ? running : null;
    }

    /** Starts downloading on a thread of its own; returns the progress to show, or the one already running. */
    public static synchronized Progress start(Component component) {
        if (running != null && !running.finished) {
            return running;
        }
        Progress progress = new Progress();
        long total = 0;
        for (Part part : component.parts()) {
            total += part.size();
        }
        progress.total = total;
        running = progress;
        runningComponent = component;

        Thread worker = new Thread(() -> {
            try {
                download(component, progress);
            } catch (Exception e) {
                if (progress.cancelled) {
                    RadianteClient.LOGGER.info("Download of {} cancelled", component.id);
                } else {
                    RadianteClient.LOGGER.warn("Downloading {} failed", component.id, e);
                    progress.error = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                }
                deleteDownloads(component);
            } finally {
                progress.finished = true;
            }
        }, "Radiante upscaler download");
        worker.setDaemon(true);
        progress.worker = worker;
        worker.start();
        return progress;
    }

    /** Stops a download; what came of it is deleted. */
    public static synchronized void cancel(Component component) {
        Progress progress = running(component);
        if (progress == null || progress.finished) {
            return;
        }
        progress.cancelled = true;
        Thread worker = progress.worker;
        if (worker != null) {
            // Out of a read that waits for a server which does not answer.
            worker.interrupt();
        }
        running = null;
        runningComponent = null;
    }

    private static Path downloadOf(Part part) {
        Path target = dir().resolve(part.target());
        return target.resolveSibling(target.getFileName() + ".download");
    }

    private static void deleteDownloads(Component component) {
        for (Part part : component.parts()) {
            try {
                Files.deleteIfExists(downloadOf(part));
            } catch (IOException ignored) {
                // Left over; the next download writes over it.
            }
        }
    }

    /**
     * Development: RADIANTE_DOWNLOAD_MIRROR, an address the files are fetched from by their name alone, to test
     * downloads without the 115 MB. Their hashes are checked all the same.
     */
    private static String address(Part part) {
        String mirror = System.getenv("RADIANTE_DOWNLOAD_MIRROR");
        return mirror == null || mirror.isBlank() ? part.url()
            : mirror + "/" + part.url().substring(part.url().lastIndexOf('/') + 1);
    }

    /** Whether the very file is in place already: deleted in this session while it was loaded, for one. */
    private static boolean inPlace(Part part) throws Exception {
        Path target = dir().resolve(part.target());
        if (!Files.exists(target) || Files.size(target) != part.size()) {
            return false;
        }
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(target)) {
            byte[] buffer = new byte[1 << 16];
            int n;
            while ((n = in.read(buffer)) > 0) {
                digest.update(buffer, 0, n);
            }
        }
        return HexFormat.of().formatHex(digest.digest()).equals(part.sha256());
    }

    private static void download(Component component, Progress progress) throws Exception {
        boolean update = isInstalled(component);
        long before = 0;
        java.util.List<Part> fetched = new java.util.ArrayList<>();
        try (HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20)).build()) {
            try {
                for (Part part : component.parts()) {
                    if (!inPlace(part)) {
                        fetch(client, part, progress, before);
                        fetched.add(part);
                    }
                    before += part.size();
                    progress.done = before;
                }
            } finally {
                // Not waited for: a cancelled transfer would hold the thread until the server ended it.
                client.shutdownNow();
            }
        }
        if (progress.cancelled) {
            throw new InterruptedException("cancelled");
        }
        // Only once every file is there and is the right one: a download that stops halfway installs nothing.
        for (Part part : fetched) {
            try {
                Files.move(downloadOf(part), dir().resolve(part.target()), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException inUse) {
                if (!update) {
                    throw inUse;
                }
                // The old library is loaded: the new one waits beside it and goes in at the next start.
                progress.staged = true;
            }
        }
        RadianteClient.LOGGER.info("Downloaded {}{}", component.id,
            progress.staged ? "; it takes effect after restarting the game" : "");
        synchronized (UpscalerDownloads.class) {
            state().setProperty(component.id + ".delete", "false");
            state().setProperty(component.id + ".removed", "false");
            deletedNow.remove(component);
            state().remove(component.id + ".update_skipped");
            if (component == Component.DLSS) {
                state().setProperty("dlss.source", "downloaded");
            }
            saveState();
        }
    }

    private static void fetch(HttpClient client, Part part, Progress progress, long before) throws Exception {
        Path temp = downloadOf(part);
        Files.createDirectories(temp.getParent());
        String address = address(part);
        HttpResponse<InputStream> response = client.send(
            HttpRequest.newBuilder(URI.create(address)).timeout(Duration.ofMinutes(10)).build(),
            HttpResponse.BodyHandlers.ofInputStream());
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream body = response.body(); OutputStream out = Files.newOutputStream(temp)) {
            if (response.statusCode() != 200) {
                throw new IOException("HTTP " + response.statusCode() + " for " + address);
            }
            InputStream in = body;
            if (part.zipEntry() != null) {
                ZipInputStream zip = new ZipInputStream(body);
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null && !entry.getName().equals(part.zipEntry())) {
                    // Skip to the one file wanted from the SDK archive.
                }
                if (entry == null) {
                    throw new IOException(part.zipEntry() + " not found in " + address);
                }
                in = zip;
            }
            byte[] buffer = new byte[1 << 16];
            long written = 0;
            int n;
            while ((n = in.read(buffer)) > 0) {
                if (progress.cancelled) {
                    throw new InterruptedException("cancelled");
                }
                out.write(buffer, 0, n);
                digest.update(buffer, 0, n);
                written += n;
                progress.done = before + Math.min(written, part.size());
            }
        }
        if (!HexFormat.of().formatHex(digest.digest()).equals(part.sha256())) {
            throw new IOException("checksum mismatch for " + part.target());
        }
    }

    // ---- using it at once ----

    private static String moduleOf(Component component) {
        return component == Component.DLSS ? com.g2806.radiante.client.pipeline.Pipeline.DLSS_MODULE_NAME
            : com.g2806.radiante.client.pipeline.PipelineSettings.XESS_MODULE_NAME;
    }

    /**
     * Whether a render module is one of an upscaler the player deleted: its library stays loaded until the game ends,
     * so the renderer still has it. From the next start on the renderer knows best: the driver may bring its own.
     */
    public static boolean isModuleRemoved(String module) {
        for (Component component : Component.values()) {
            if (moduleOf(component).equals(module)) {
                return deletedNow.contains(component);
            }
        }
        return false;
    }

    /**
     * Starts a component that was just installed, in the running game. False when the Vulkan device was made without
     * something it needs: it is then there after a restart, whose first menu offers to switch to it.
     */
    public static boolean enableNow(Component component) {
        boolean[] ready = new boolean[1];
        // The stack the renderer is initialised with, as this is a part of that.
        Thread thread = new Thread(null, () -> {
            try {
                if (component == Component.XESS) {
                    // The renderer's library binds to it by name, so it has to be loaded first.
                    System.load(dir().resolve("libxess.dll").toAbsolutePath().toString());
                }
                com.g2806.radiante.client.pipeline.Pipeline.useDriverDlss(prefersDriver());
                ready[0] = com.g2806.radiante.client.pipeline.Pipeline.enableUpscalerNative(moduleOf(component));
            } catch (LinkageError e) {
                RadianteClient.LOGGER.warn("Could not start {} in the running game", component.id, e);
            }
        }, "Radiante upscaler start", 512L * 1024L * 1024L);
        thread.start();
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        RadianteClient.LOGGER.info("{} {}", component.id, ready[0] ? "is ready" : "needs a restart");
        if (!ready[0]) {
            state().setProperty(component.id + ".switch", "true");
            saveState();
        }
        return ready[0];
    }
}
