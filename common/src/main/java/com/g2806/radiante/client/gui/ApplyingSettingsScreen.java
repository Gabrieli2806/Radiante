package com.g2806.radiante.client.gui;

import com.g2806.radiante.client.pipeline.Pipeline;
import com.g2806.radiante.client.pipeline.PipelineBuild;
import com.g2806.radiante.client.proxy.vulkan.RendererProxy;
import com.g2806.radiante.compat.VersionCompat;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Shown while the pipeline is rebuilt after a settings change, for the change that cannot be compiled in the
 * background with the old settings drawing (BackgroundRebuild). The message is drawn first; the build then runs on the
 * worker of PipelineCompile and is waited for a few seconds, and one that takes longer goes on behind the game.
 */
final class ApplyingSettingsScreen extends VersionCompat.DrawnScreen {

    /** Frames drawn before rebuilding, so the message is on screen when the render thread stops. */
    private static final int FRAMES_BEFORE_BUILD = 2;

    private final Screen next;
    private int framesShown;
    private boolean built;

    ApplyingSettingsScreen(Screen next) {
        super(Component.translatable("options.radiante.applying"));
        this.next = next;
    }

    @Override
    protected boolean extractOwnBackground(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, this.width, this.height, 0xFF0E1010);
        return true;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int centerX = this.width / 2;
        int centerY = this.height / 2;
        drawIcon(graphics, centerX, centerY - 62);
        graphics.centeredText(this.font, this.title, centerX, centerY - 20, 0xFFFFFFFF);
        // The detail is a sentence or two: wrapped to the screen, with the bar below however many lines it takes.
        int detailY = centerY - 6;
        for (var line : this.font.split(Component.translatable("options.radiante.applying.detail"),
            Math.min(360, this.width - 40))) {
            graphics.centeredText(this.font, line, centerX, detailY, Theme.TEXT_DIM);
            detailY += this.font.lineHeight + 2;
        }
        int barWidth = Math.min(240, this.width - 40);
        int x = centerX - barWidth / 2;
        int y = detailY + 6;
        graphics.fill(x - 1, y - 1, x + barWidth + 1, y + 7, 0xFFFFFFFF);
        graphics.fill(x, y, x + barWidth, y + 6, 0xFF000000);
        int filled = Math.min(barWidth, barWidth * (this.framesShown + 1) / (FRAMES_BEFORE_BUILD + 2));
        graphics.fill(x, y, x + filled, y + 6, Theme.ACCENT);
        this.framesShown++;
    }

    /** The mod's icon (the one beside its name in the settings), centred on {@code centerX} with its top at y. */
    static void drawIcon(GuiGraphicsExtractor graphics, int centerX, int y) {
        VersionCompat.blit(graphics, ICON, centerX - ICON_SIZE / 2, y, 0.0f, 0.0f, ICON_SIZE, ICON_SIZE, ICON_SIZE,
            ICON_SIZE);
    }

    private static final net.minecraft.resources.Identifier ICON =
        net.minecraft.resources.Identifier.fromNamespaceAndPath("radiante", "textures/gui/settings/icon.png");
    private static final int ICON_SIZE = 32;

    @Override
    public void tick() {
        if (this.built || this.framesShown < FRAMES_BEFORE_BUILD) {
            return;
        }
        this.built = true;
        // A build that started since this screen was asked for: the change waits for its end, not the game.
        if (BackgroundRebuild.waitForCompile()) {
            this.minecraft.gui.setScreen(this.next);
            return;
        }
        PipelineBuild.build();
        Boolean finished = buildOnWorker();
        if (finished == null) {
            rebuildKeepingWindowAlive();
        }
        if (Boolean.FALSE.equals(finished)) {
            // Still compiling: its popup tells how that goes. Only a description that could not be made is said now.
            if (PipelineBuild.takeStructuralChange()) {
                RebuildToast.failed(this.minecraft, PipelineBuild.lastBuildError());
            }
        } else {
            BackgroundRebuild.finish(this.minecraft);
        }
        this.minecraft.gui.setScreen(this.next);
    }

    /**
     * Builds the new pipeline on the worker every world frame builds on (PipelineCompile) and waits a few seconds for
     * it; one that takes longer (a shader pack or a combination of settings compiled for the first time, minutes on a
     * first start) carries on there while the game goes on, the world drawn without ray tracing meanwhile and a popup
     * showing the progress. True when it finished while waited for, false when it goes on behind the game, null where
     * the frames cannot do without tracing (VR, Photo Mode), which wait here as before.
     */
    private Boolean buildOnWorker() {
        if (!com.g2806.radiante.client.render.RadianteRenderer.isActive()
            || com.g2806.radiante.client.compat.vivecraft.VivecraftCompat.isVrActive()
            || com.g2806.radiante.client.photo.PhotoMode.isActive()) {
            return null;
        }
        int[] size = PipelineWarmUp.traceSize(this.minecraft);
        PipelineCompile.start(size[0], size[1], true, "a settings change");
        return PipelineCompile.waitOrHandOver(this.minecraft);
    }

    /**
     * The renderer compiles its shaders and pipelines for the new settings, which takes seconds. Left to the next
     * frame it held the render thread inside one native call: no window messages were answered and the system
     * marked the game "not responding". Here it runs on a worker thread while this thread keeps answering the
     * window and puts the progress in the title bar - the screen itself cannot be redrawn meanwhile, since drawing
     * shares the device with the rebuild.
     */
    private void rebuildKeepingWindowAlive() {
        if (!com.g2806.radiante.client.render.RadianteRenderer.isActive()) {
            return;
        }
        // Outside a world the pipeline is built at the size the first world frame will ask for (as the start-up
        // warm-up does), so that frame does not build it again; in one, where the frames already have a size, as is.
        int[] size = this.minecraft.level == null ? PipelineWarmUp.traceSize(this.minecraft) : null;
        Runnable build = size != null ? () -> RendererProxy.warmUpPipeline(size[0], size[1])
            : RendererProxy::rebuildPendingPipeline;
        // The same large stack the renderer is initialised with: shader includes are resolved recursively.
        Thread worker = new Thread(null, build, "Radiante pipeline rebuild", 512L * 1024L * 1024L);
        worker.start();
        int shown = -1;
        try {
            while (worker.isAlive()) {
                VersionCompat.pumpWindowEvents();
                int percent = RendererProxy.rebuildProgress();
                if (percent != shown) {
                    shown = percent;
                    // Shaders first, then the passes' pipelines (1000 + percent), then a last stretch with no count.
                    String key = percent >= 1100 ? "options.radiante.applying.window_title.finishing"
                        : percent >= 1000 ? "options.radiante.applying.window_title.pipelines"
                        : "options.radiante.applying.window_title";
                    this.minecraft.getWindow().setTitle(Component.translatable(key, percent % 1000).getString());
                }
                worker.join(15L);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            this.minecraft.updateTitle();
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
