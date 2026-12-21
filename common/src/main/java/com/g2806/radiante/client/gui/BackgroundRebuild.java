package com.g2806.radiante.client.gui;

import com.g2806.radiante.client.RadianteClient;
import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.pipeline.Pipeline;
import com.g2806.radiante.client.pipeline.PipelineBuild;
import com.g2806.radiante.client.render.RadianteRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Applies a settings change that needs the pipeline built again without stopping the game: the renderer compiles the
 * new shaders and ray tracing pipelines in the background ({@link Pipeline#prewarm()}) while the world keeps drawing
 * with the old settings and a popup in the top right corner ({@link RebuildToast}) shows the progress; then the
 * ordinary build runs, which finds everything compiled and costs a short hitch instead of seconds behind
 * {@link ApplyingSettingsScreen}. Outside a world nothing is drawn by the renderer, so there is nothing to keep
 * running, but a build that compiles shaders still cannot be left to the first frame of the next world: that frame
 * stood still for the compile (minutes, the first time a shader pack is used) with nothing on screen to say why. It
 * goes through the wait screen too, which compiles at the size that frame will ask for; only a build that compiles
 * nothing (no ray tracing, VR) is described to the renderer at once, and the popup reports it. The wait screen is
 * also what a world that is open gets when the change cannot be prewarmed (another shader pack, a failed compile).
 *
 * <p>A change made while a build already runs on its worker ({@link PipelineCompile}: a first start, minutes of the
 * driver's time) waits for that build to end and is applied then. Handing it over at once would stop the render
 * thread behind the lock the build holds until it is done, with the game looking frozen.
 */
public final class BackgroundRebuild {

    /** A rebuild between (a window resize) stops a prewarm; it is started again this many times at most. */
    private static final int MAX_RESTARTS = 3;
    /** Shares of the progress line: the driver's pipeline compile takes most of the time. */
    private static final float SHADER_SHARE = 0.3f;

    private static final int[] STATUS = new int[5];
    private static boolean active;
    /** The prewarm could not finish: the wait screen opens once no settings screen is in the way. */
    private static boolean fallbackPending;
    /** A change waits for the build running on the worker to end before it is applied. */
    private static boolean waitingForCompile;
    private static int restarts;

    private BackgroundRebuild() {
    }

    /**
     * Starts applying the pipeline change in the background; the caller opens its next screen at once. False when
     * that is not possible: the caller shows {@link ApplyingSettingsScreen} instead. Starting again while one runs
     * restarts it with the newest values.
     */
    static boolean start() {
        if (waitForCompile()) {
            return true;
        }
        if (!RadianteRenderer.isActive() || !PipelineBuild.prewarm()) {
            return false;
        }
        active = true;
        RebuildToast.running(Minecraft.getInstance(), 0.0f, Component.translatable("toast.radiante.starting"));
        fallbackPending = false;
        restarts = 0;
        if (Options.debugLogging) {
            RadianteClient.LOGGER.info("[settings] compiling the new pipeline in the background");
        }
        return true;
    }

    /**
     * While a build runs on the worker, keeps the change for its end (tick) and returns true; the popup of that build
     * goes on showing meanwhile. False when none runs.
     */
    static boolean waitForCompile() {
        if (!PipelineCompile.running()) {
            return false;
        }
        waitingForCompile = true;
        // The change that is applied after the build carries what these two were about.
        active = false;
        fallbackPending = false;
        return true;
    }

    /** Whether a change waits for the build running on the worker, so nothing of it was handed over yet. */
    static boolean waitingForCompile() {
        return waitingForCompile;
    }

    /**
     * Whether a change is still being applied: compiling in the background, or waiting for a running build or for
     * the wait screen.
     */
    static boolean busy() {
        return active || fallbackPending || waitingForCompile;
    }

    /**
     * The wait screen at once over the settings, for a change that could not be compiled in the background while
     * Before / After waits for it: the wait screen otherwise opens only once the settings close.
     */
    static void showWaitScreenNow(Minecraft minecraft) {
        if (!fallbackPending || minecraft.level == null) {
            return;
        }
        fallbackPending = false;
        if (PipelineBuild.takeStructuralChange()) {
            minecraft.gui.setScreen(new ApplyingSettingsScreen(minecraft.gui.screen()));
        }
    }

    /** Opens the screen next, through the wait screen only when the change cannot be applied in the background. */
    static void open(Minecraft minecraft, Screen next, boolean rebuild) {
        if (rebuild && !start()) {
            if (minecraft.level == null && !compilesOutsideWorld()) {
                buildNow(minecraft);
            } else {
                next = new ApplyingSettingsScreen(next);
            }
        }
        minecraft.gui.setScreen(next);
    }

    /**
     * Applies a pending build without changing screens when it can: in the background, else built at once outside a
     * world, else behind the wait screen over whatever is open. For changes that come from no screen (a folder pack's
     * files, a command).
     */
    public static void apply(Minecraft minecraft) {
        if (start()) {
            return;
        }
        if (minecraft.level == null && !compilesOutsideWorld()) {
            buildNow(minecraft);
        } else {
            minecraft.gui.setScreen(new ApplyingSettingsScreen(minecraft.gui.screen()));
        }
    }

    /**
     * Whether a build outside a world has shaders to compile, which the wait screen then does: the renderer runs and
     * traces (not with ray tracing off or in VR, where a world frame compiles nothing of the sort).
     */
    private static boolean compilesOutsideWorld() {
        return RadianteRenderer.isActive() && RadianteRenderer.isRayTracingEnabled()
            && !com.g2806.radiante.client.compat.vivecraft.VivecraftCompat.isVrActive();
    }

    /**
     * The build outside a world that compiles nothing: it only hands the description to the renderer, so it is quick
     * and needs no screen. The popup tells how it went.
     */
    private static void buildNow(Minecraft minecraft) {
        active = false;
        fallbackPending = false;
        PipelineBuild.build();
        finish(minecraft);
    }

    /** The popup's last state for a build that just ran: applied, or why it was not. */
    static void finish(Minecraft minecraft) {
        if (PipelineBuild.takeStructuralChange()) {
            RebuildToast.failed(minecraft, PipelineBuild.lastBuildError());
        } else {
            RebuildToast.done(minecraft);
        }
    }

    /** Every client tick: follows the prewarm and builds once it is done. */
    public static void tick(Minecraft minecraft) {
        // Everything below hands something to the renderer, which would wait for the build.
        if (PipelineCompile.running()) {
            return;
        }
        boolean kept = PipelineBuild.pushKeptRuntimeChanges();
        if (waitingForCompile || !kept) {
            waitingForCompile = false;
            apply(minecraft);
            return;
        }
        if (fallbackPending) {
            openWaitScreen(minecraft);
            return;
        }
        if (!active) {
            return;
        }
        if (!RadianteRenderer.isActive()) {
            // The change stays pending (PipelineBuild.takeStructuralChange): the build that starts the renderer again
            // carries it.
            active = false;
            return;
        }
        try {
            Pipeline.prewarmStatus(STATUS);
        } catch (UnsatisfiedLinkError olderRenderer) {
            STATUS[0] = Pipeline.PREWARM_FAILED;
        }
        switch (STATUS[0]) {
            case Pipeline.PREWARM_RUNNING -> showProgress(minecraft);
            case Pipeline.PREWARM_DONE -> {
                active = false;
                // A build since (another screen's, a dev command's) already carried the change.
                if (PipelineBuild.takeStructuralChange()) {
                    PipelineBuild.build();
                    finish(minecraft);
                } else {
                    RebuildToast.done(minecraft);
                }
            }
            case Pipeline.PREWARM_CANCELLED -> {
                if (!PipelineBuild.takeStructuralChange()) {
                    active = false;
                } else if (restarts >= MAX_RESTARTS || !PipelineBuild.prewarm()) {
                    fallBack();
                } else {
                    restarts++;
                }
            }
            // Failed, or no prewarm at all (the renderer was started again).
            default -> fallBack();
        }
    }

    private static void fallBack() {
        active = false;
        fallbackPending = PipelineBuild.takeStructuralChange();
        if (fallbackPending && Minecraft.getInstance().level == null && !compilesOutsideWorld()) {
            // No world to keep playing in and nothing to compile, so no wait screen: build now.
            buildNow(Minecraft.getInstance());
        }
    }

    /**
     * The wait screen over whatever is open, except a settings screen: replacing it would drop its unapplied choices,
     * and applying them starts the change again anyway.
     */
    private static void openWaitScreen(Minecraft minecraft) {
        Screen current = minecraft.gui.screen();
        if (current instanceof RadianteOptionsScreen || current instanceof ShareSettingsScreen
            || current instanceof ApplyingSettingsScreen) {
            return;
        }
        fallbackPending = false;
        if (PipelineBuild.takeStructuralChange() && !active) {
            minecraft.gui.setScreen(new ApplyingSettingsScreen(current));
        }
    }

    private static void showProgress(Minecraft minecraft) {
        float shaders = STATUS[2] > 0 ? STATUS[1] / (float) STATUS[2] : 0.0f;
        float pipelines = STATUS[4] > 0 ? STATUS[3] / (float) STATUS[4] : 0.0f;
        int percent = Math.min(99, (int) (100.0f * (SHADER_SHARE * shaders + (1.0f - SHADER_SHARE) * pipelines)));
        Component status = shaders < 1.0f ? Component.translatable("toast.radiante.compiling", percent)
            : Component.translatable("toast.radiante.pipelines", percent);
        RebuildToast.running(minecraft, percent / 100.0f, status);
    }
}
