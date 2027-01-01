package com.g2806.radiante.client.gui;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.pipeline.Pipeline;
import com.g2806.radiante.client.pipeline.PipelineBuild;
import com.g2806.radiante.client.proxy.vulkan.RendererProxy;
import com.g2806.radiante.client.proxy.vulkan.TextureProxy;
import com.g2806.radiante.compat.VersionCompat;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Builds the world pipeline on a worker thread, never on the render thread.
 *
 * <p>The first build after an install, an update of the shaders or a new graphics driver compiles every pass from
 * nothing, which can take from seconds to minutes. Run inside a world frame it would hold the render thread for all of
 * it, and the system offer to close a game that is "not responding". So every build a frame would start
 * runs on a worker (the renderer's own lock keeps frames out meanwhile), and Minecraft's texture calls, which need
 * that lock too, are kept in {@link TextureProxy} until it is done. The frame waits a few seconds for it, answering
 * the window, so the quick builds of an ordinary settings change or a resize still show nothing; a longer one hands the
 * world to Minecraft's own renderer meanwhile, as an Iris shader pack does, with a popup that shows the progress, and
 * ray tracing comes back by itself once the build is done.
 *
 * <p>The start-up warm-up ({@link PipelineWarmUp}) builds through here too, so a world joined while it runs waits for
 * it the same way instead of standing still behind the renderer's lock.
 */
public final class PipelineCompile {

    /** How long a frame waits for a build before the world is drawn without ray tracing meanwhile. */
    private static final long WAIT_NANOS = 3_000_000_000L;
    /** Shares of the progress line: the driver's pipeline compile takes most of the time. */
    private static final float SHADER_SHARE = 0.3f;
    /** Between one pass and the next the line moves on a curve that nears its end at this pace. */
    private static final float PIPELINE_SECONDS = 90.0f;

    /** One build on the worker; its outcome is null while it runs, then "" or the reason it failed. */
    static final class Run {
        private final AtomicReference<String> outcome = new AtomicReference<>();
        private final long startedAt = System.nanoTime();
        private final boolean ownPopup;
        private Thread thread;
        /** The build failed and another pipeline, one that this machine has, takes its place. */
        private boolean replaced;
        private int[] size;

        private Run(boolean ownPopup) {
            this.ownPopup = ownPopup;
        }

        /** Null while the build runs, then "" when it succeeded or the reason it failed. */
        String outcome() {
            return outcome.get();
        }

        boolean replaced() {
            return replaced;
        }

        long millis() {
            return (System.nanoTime() - startedAt) / 1_000_000L;
        }
    }

    private static Run current;
    /** The world is drawn by Minecraft's renderer while a build runs (read by RadianteRenderer.isRayTracingEnabled). */
    private static volatile boolean vanillaMeanwhile;
    /** Minecraft's sections must be built again for whichever renderer draws next; done from the client tick. */
    private static boolean sectionsChanged;
    /** The progress shown last, so the popup is not rebuilt every tick for nothing. */
    private static int shownProgress = -1;

    private PipelineCompile() {
    }

    /** The size of the build that failed, while nothing has been built since: there is no picture to trace then. */
    private static int[] failedAt;

    /**
     * Whether the world is drawn without ray tracing because its pipeline is still being built, or could not be: the
     * renderer has nothing to draw it with, and the player would look at nothing.
     */
    public static boolean handsWorldToVanilla() {
        return vanillaMeanwhile || failedAt != null;
    }

    /** Another pipeline was described: whatever failed before is worth another try. */
    public static void anotherDescribed() {
        if (failedAt != null) {
            failedAt = null;
            sectionsChanged = true;
        }
    }

    /** Whether a build runs on the worker now. */
    public static boolean running() {
        return current != null && current.outcome() == null;
    }

    /**
     * Starts building the pipeline at the given trace size on a worker thread, or returns the build already running.
     * The popup is the caller's to show when {@code ownPopup} is false.
     */
    static Run start(int traceWidth, int traceHeight, boolean ownPopup, String why) {
        if (running()) {
            return current;
        }
        // One that ended since the last tick hands its kept texture calls over first.
        finishIfDone(Minecraft.getInstance());
        Run run = new Run(ownPopup);
        run.size = new int[] {traceWidth, traceHeight};
        TextureProxy.startDeferring();
        // The renderer compiles shaders recursively, so the thread gets the same large stack its start-up has.
        run.thread = new Thread(null, () -> {
            String result;
            try {
                devSlowBuild();
                result = RendererProxy.warmUpPipeline(traceWidth, traceHeight) ? ""
                    : "the pipeline could not be built";
            } catch (Throwable e) {
                result = e.toString();
            }
            run.outcome.set(result);
        }, "Radiante pipeline build", 512L * 1024L * 1024L);
        run.thread.setDaemon(true);
        current = run;
        shownProgress = -1;
        run.thread.start();
        RadianteClient.LOGGER.info("[compile] building the pipeline at {}x{} on a worker ({})", traceWidth,
            traceHeight, why);
        return run;
    }

    /**
     * Development: {@code RADIANTE_DEV_SLOW_BUILD=<ms>} holds every build on the worker that long first, so what the
     * player sees during a first start's compile can be checked without emptying the driver's cache each time.
     */
    private static void devSlowBuild() throws InterruptedException {
        String slow = System.getenv("RADIANTE_DEV_SLOW_BUILD");
        if (slow != null && !slow.isBlank()) {
            Thread.sleep(Long.parseLong(slow.trim()));
        }
    }

    /**
     * Asked by the renderer before anything of a world frame reaches the native side; false when the frame is not to
     * be traced. A build the frame would start (a change pending, another size, nothing built yet) starts on the
     * worker instead, and a build already running is waited for a few seconds; past them the world is handed to
     * Minecraft until the build is done. {@code mayDefer} is false where the frame cannot do without tracing (VR, Photo
     * Mode): there a build that is not running yet is left to the frame, as before.
     */
    public static boolean beforeTrace(Minecraft minecraft, boolean mayDefer) {
        finishIfDone(minecraft);
        if (!running()) {
            if (!mayDefer) {
                return true;
            }
            int[] size = PipelineWarmUp.traceSize(minecraft);
            if (!RendererProxy.rebuildPendingFor(size[0], size[1])) {
                return true;
            }
            start(size[0], size[1], true, "a world frame");
        }
        return waitOrHandOver(minecraft);
    }

    /**
     * Waits a few seconds for the running build; true when it finished meanwhile. Past them the world is drawn by
     * Minecraft until it is done.
     */
    static boolean waitOrHandOver(Minecraft minecraft) {
        if (waitBriefly()) {
            finishIfDone(minecraft);
            return true;
        }
        if (!vanillaMeanwhile && minecraft.level != null) {
            vanillaMeanwhile = true;
            sectionsChanged = true;
            RadianteClient.LOGGER.info("[compile] the build takes longer: the world is drawn without ray tracing "
                + "until it is done");
        }
        return false;
    }

    /**
     * At shutdown: waits up to {@code millis} for a running build; true when none runs by then. A build cannot be
     * stopped inside the driver, and the device must not be destroyed under it.
     */
    public static boolean awaitEnd(long millis) {
        Run run = current;
        Thread thread = run != null ? run.thread : null;
        if (thread == null || run.outcome() != null) {
            return true;
        }
        try {
            thread.join(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return run.outcome() != null;
    }

    /** Waits for the build on the render thread, answering the window meanwhile; true when it finished. */
    private static boolean waitBriefly() {
        Run run = current;
        if (run == null || run.thread == null) {
            return true;
        }
        long deadline = System.nanoTime() + WAIT_NANOS;
        try {
            while (run.outcome() == null && System.nanoTime() < deadline) {
                VersionCompat.pumpWindowEvents();
                run.thread.join(15L);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return run.outcome() != null;
    }

    /** Every client tick: ends a finished build and keeps the popup of a running one. */
    public static void tick(Minecraft minecraft) {
        finishIfDone(minecraft);
        // Once a second: an upscaler that was built and then drew nothing is no longer offered (dlss_module.cpp).
        if (++upscalerLook >= 20 && !running() && failedAt == null) {
            upscalerLook = 0;
            goOnWithoutUpscaler(minecraft);
        }
        if (failedAt != null && !java.util.Arrays.equals(failedAt, PipelineWarmUp.traceSize(minecraft))) {
            // Another size of the window may have room where this one had none.
            anotherDescribed();
        }
        if (sectionsChanged && minecraft.level != null && minecraft.levelExtractor != null) {
            sectionsChanged = false;
            minecraft.levelExtractor.allChanged();
        }
        Run run = current;
        if (run != null && run.ownPopup && run.outcome() == null) {
            showProgress(minecraft, run, Component.translatable("toast.radiante.compile.title"));
        }
    }

    /** On the render thread: hands the kept texture calls over and gives the world back to ray tracing. */
    static void finishIfDone(Minecraft minecraft) {
        Run run = current;
        if (run == null || run.outcome() == null || run.thread == null) {
            return;
        }
        run.thread = null;
        int calls = TextureProxy.stopDeferring();
        String result = run.outcome();
        RadianteClient.LOGGER.info("[compile] {} after {} ms; {} texture calls kept meanwhile",
            result.isEmpty() ? "built" : "failed (" + result + ")", run.millis(), calls);
        if (vanillaMeanwhile) {
            vanillaMeanwhile = false;
            sectionsChanged = true;
        }
        if (!result.isEmpty()) {
            run.replaced = goOnWithoutUpscaler(minecraft);
            if (run.replaced) {
                return;
            }
            failedAt = run.size;
            sectionsChanged = true;
        }
        if (run.ownPopup) {
            if (result.isEmpty() && System.nanoTime() < noticeUntil) {
                return;
            }
            if (result.isEmpty()) {
                RebuildToast.done(minecraft, Component.translatable("toast.radiante.warmup.done"),
                    Component.translatable("toast.radiante.warmup.done.detail"));
            } else {
                RebuildToast.failed(minecraft, Component.translatable("toast.radiante.warmup.failed"), result);
            }
        }
    }

    private static int upscalerLook;
    /** Until when the popup of an upscaler that is gone stays: the one of the build in its place would take it away. */
    private static long noticeUntil;

    /** Describes the best pipeline without the upscaler in use when that is not there any more, and tells the player. */
    private static boolean goOnWithoutUpscaler(Minecraft minecraft) {
        String wanted = Pipeline.INSTANCE.getActivePresetName();
        if (!PipelineBuild.leaveMissingUpscaler()) {
            return false;
        }
        noticeUntil = System.nanoTime() + 12_000_000_000L;
        String detail = Pipeline.isDlssDriverTooOld() ? "toast.radiante.upscaler_missing.driver"
            : "toast.radiante.upscaler_missing.detail";
        RebuildToast.failed(minecraft, Component.translatable("toast.radiante.upscaler_missing"),
            Component.translatable(detail, Component.translatable(wanted),
                Component.translatable(Pipeline.INSTANCE.getActivePresetName())).getString());
        return true;
    }

    /**
     * The popup of a running build: the shaders' count, then the passes the driver has compiled. One pass may take it
     * long on a first start, so that part shows the time spent and a line that keeps moving.
     */
    static void showProgress(Minecraft minecraft, Run run, Component title) {
        int raw = RendererProxy.rebuildProgress();
        long seconds = run.millis() / 1000L;
        float progress;
        Component status;
        if (raw >= 1000) {
            int percent = Math.min(raw - 1000, 100);
            float pipelines = Math.max(percent / 100.0f, 1.0f - (float) Math.exp(-seconds / PIPELINE_SECONDS));
            progress = SHADER_SHARE + (1.0f - SHADER_SHARE) * pipelines;
            status = Component.translatable("toast.radiante.pipelines.time",
                String.format("%d:%02d", seconds / 60L, seconds % 60L));
        } else {
            progress = SHADER_SHARE * raw / 100.0f;
            status = raw > 0 ? Component.translatable("toast.radiante.compiling", raw)
                : Component.translatable("toast.radiante.starting");
        }
        if (System.nanoTime() < noticeUntil) {
            return;
        }
        int shown = (int) (progress * 1000.0f) * 1000 + (int) Math.min(seconds, 999L);
        if (shown == shownProgress) {
            return;
        }
        shownProgress = shown;
        RebuildToast.running(minecraft, Math.min(progress, 0.99f), title, status);
    }
}
