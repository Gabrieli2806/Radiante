package com.g2806.radiante.client.gui;

import com.g2806.radiante.client.download.UpscalerDownloads;
import com.g2806.radiante.client.download.UpscalerDownloads.Component;
import com.g2806.radiante.client.download.UpscalerDownloads.Progress;
import com.g2806.radiante.compat.VersionCompat;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;

/**
 * Asks before downloading DLSS or XeSS (see {@link UpscalerDownloads}), shows the download with a progress bar, and
 * confirms deleting one. On the title screen it offers the upscaler that suits the GPU; from the settings it is
 * reached by choosing one that is not downloaded yet.
 */
public class UpscalerDownloadScreen extends VersionCompat.DrawnScreen {

    public enum Mode {
        /** Offered on startup: download, not now, or never ask again. */
        OFFER,
        /** An installed one has a newer version: update, not now, or skip this version. */
        UPDATE,
        /** Chosen in the settings: download or cancel. */
        CONFIRM,
        /** Delete or cancel. */
        DELETE,
        /** Installed or removed: the only way on is restarting the game. */
        RESTART,
        /** Installed and usable after the restart: switch the pipeline to it, or keep the current one. */
        SWITCH
    }

    private static final int WIDGET_WIDTH = 240;

    private final Screen parent;
    private final Component component;
    private final Mode mode;
    private Progress progress;
    private boolean layoutForProgress;

    public UpscalerDownloadScreen(Screen parent, Component component, Mode mode) {
        super(net.minecraft.network.chat.Component.translatable("screen.radiante.download." + component.id + ".title"));
        this.parent = parent;
        this.component = component;
        this.mode = mode;
        this.progress = mode == Mode.RESTART || mode == Mode.SWITCH ? null : UpscalerDownloads.running(component);
    }

    private static net.minecraft.network.chat.Component text(String key, Object... args) {
        return net.minecraft.network.chat.Component.translatable(key, args);
    }

    /** The pipeline that uses an upscaler. */
    public static com.g2806.radiante.client.pipeline.Presets presetOf(Component component) {
        return component == Component.DLSS ? com.g2806.radiante.client.pipeline.Presets.RT_DLSSRR
            : com.g2806.radiante.client.pipeline.Presets.RT_NRD_XESS;
    }

    /**
     * Whether the active pipeline already runs this upscaler. DLSS counts with Ray Reconstruction off too: offering
     * to switch to DLSS there would only turn Ray Reconstruction back on.
     */
    public static boolean isInUse(Component component) {
        var active = com.g2806.radiante.client.pipeline.Presets.byKey(
            com.g2806.radiante.client.pipeline.Pipeline.INSTANCE.getActivePresetName());
        if (active == null) {
            return false;
        }
        return component == Component.DLSS ? active.usesDlss() : active == presetOf(component);
    }

    public boolean isRestartScreen() {
        return this.mode == Mode.RESTART;
    }

    /** A download that is running: the screen stays until it ends (the game then asks for the restart it needs). */
    private boolean downloading() {
        Progress current = this.progress;
        return current != null && !current.finished && current.error == null;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return this.mode != Mode.RESTART && !downloading();
    }

    @Override
    protected void init() {
        this.layoutForProgress = this.progress != null;
        LinearLayout layout = LinearLayout.vertical().spacing(8);
        layout.defaultCellSetting().alignHorizontallyCenter();
        layout.addChild(new MultiLineTextWidget(this.title, this.font).setMaxWidth(320).setCentered(true));

        if (this.mode == Mode.RESTART) {
            // The renderer sets DLSS and XeSS up when the game starts; carrying on now could load half of a change.
            layout.addChild(new MultiLineTextWidget(text("screen.radiante.download.restart.message"), this.font)
                .setMaxWidth(320).setCentered(true));
            layout.addChild(Button.builder(text("options.radiante.restart.quit"), button -> this.minecraft.stop())
                .width(WIDGET_WIDTH).build());
        } else if (this.mode == Mode.SWITCH) {
            layout.addChild(new MultiLineTextWidget(text("screen.radiante.download." + this.component.id + ".switch"),
                this.font).setMaxWidth(320).setCentered(true));
            layout.addChild(Button.builder(text("screen.radiante.download.switch.yes"), button -> {
                UpscalerDownloads.clearSwitchOffer(this.component);
                com.g2806.radiante.client.pipeline.Pipeline.switchToPresetMode(presetOf(this.component).key);
                com.g2806.radiante.client.pipeline.Pipeline.savePipeline();
                BackgroundRebuild.open(this.minecraft, this.parent, true);
            }).width(WIDGET_WIDTH).build());
            layout.addChild(Button.builder(text("screen.radiante.download.switch.no"), button -> {
                UpscalerDownloads.clearSwitchOffer(this.component);
                this.onClose();
            }).width(WIDGET_WIDTH).build());
        } else if (this.progress != null) {
            // Room for the bar and its text, drawn in extractRenderState.
            layout.addChild(new MultiLineTextWidget(net.minecraft.network.chat.Component.empty(), this.font)
                .setMaxWidth(320));
            layout.addChild(new MultiLineTextWidget(net.minecraft.network.chat.Component.literal(" \n \n "), this.font));
            // No way out while it runs, and none to carry on in the background: the libraries are loaded when the game
            // starts, so the download ends in the restart screen (RadianteClient) and nothing else is worth doing
            // meanwhile. A failed one can be left.
            if (this.progress.finished || this.progress.error != null) {
                layout.addChild(Button.builder(text(this.progress.finished ? "gui.done" : "gui.back"),
                    button -> this.onClose()).width(WIDGET_WIDTH).build());
            }
        } else if (this.mode == Mode.DELETE) {
            layout.addChild(new MultiLineTextWidget(text("screen.radiante.download.delete.message"), this.font)
                .setMaxWidth(320).setCentered(true));
            layout.addChild(Button.builder(text("screen.radiante.download.delete"), button -> {
                UpscalerDownloads.delete(this.component);
                this.minecraft.gui.setScreen(new UpscalerDownloadScreen(this.parent, this.component, Mode.RESTART));
            }).width(WIDGET_WIDTH).build());
            layout.addChild(Button.builder(text("gui.cancel"), button -> this.onClose()).width(WIDGET_WIDTH).build());
        } else {
            long megabytes = Math.round(this.component.downloadBytes / 1_000_000.0);
            boolean update = this.mode == Mode.UPDATE;
            layout.addChild(new MultiLineTextWidget(text("screen.radiante.download." + this.component.id
                + (update ? ".update" : ".message"), update ? this.component.version : megabytes, megabytes),
                this.font).setMaxWidth(320).setCentered(true));
            layout.addChild(Button.builder(text(update ? "screen.radiante.download.update"
                : "screen.radiante.download.start", megabytes), button -> {
                this.progress = UpscalerDownloads.start(this.component);
                this.rebuildWidgets();
            }).width(WIDGET_WIDTH).build());
            if (this.mode == Mode.OFFER || update) {
                layout.addChild(Button.builder(text("screen.radiante.download.later"), button -> this.onClose())
                    .width(WIDGET_WIDTH).build());
                layout.addChild(Button.builder(text(update ? "screen.radiante.download.skip_update"
                    : "screen.radiante.download.never"), button -> {
                    if (update) {
                        UpscalerDownloads.skipUpdate(this.component);
                    } else {
                        UpscalerDownloads.setDeclined(this.component, true);
                    }
                    this.onClose();
                }).width(WIDGET_WIDTH).build());
            } else {
                layout.addChild(Button.builder(text("gui.cancel"), button -> this.onClose())
                    .width(WIDGET_WIDTH).build());
            }
        }

        layout.arrangeElements();
        layout.visitWidgets(this::addRenderableWidget);
        layout.setPosition(this.width / 2 - layout.getWidth() / 2, this.height / 2 - layout.getHeight() / 2);
        this.iconY = this.height / 2 - layout.getHeight() / 2 - 40;
    }

    private int iconY;

    @Override
    public void tick() {
        // The button shows when the download ends, finished or failed.
        if (this.progress != null && (this.progress.finished || this.progress.error != null)
            && this.layoutForProgress) {
            this.layoutForProgress = false;
            this.rebuildWidgets();
        }
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        // Above the widgets, which are centred on the screen as a block.
        ApplyingSettingsScreen.drawIcon(graphics, this.width / 2, Math.max(4, this.iconY));
        Progress current = this.progress;
        if (current == null) {
            return;
        }
        int centerX = this.width / 2;
        int y = this.height / 2 - 8;
        net.minecraft.network.chat.Component status;
        int color = Theme.TEXT_DIM;
        if (current.error != null) {
            status = text("screen.radiante.download.failed", current.error);
            color = Theme.BAD;
        } else if (current.finished) {
            status = text("screen.radiante.download.finished");
            color = Theme.ACCENT;
        } else {
            status = text("screen.radiante.download.progress", current.done / 1_000_000, current.total / 1_000_000,
                Math.round(current.fraction() * 100.0f));
        }
        graphics.centeredText(this.font, status, centerX, y - 14, color);
        int barWidth = Math.min(240, this.width - 40);
        int x = centerX - barWidth / 2;
        graphics.fill(x - 1, y - 1, x + barWidth + 1, y + 7, 0xFFFFFFFF);
        graphics.fill(x, y, x + barWidth, y + 6, 0xFF000000);
        graphics.fill(x, y, x + Math.round(barWidth * current.fraction()), y + 6,
            current.error != null ? 0xFFE06060 : Theme.ACCENT);
    }

    @Override
    public void onClose() {
        if (this.mode == Mode.RESTART) {
            return;
        }
        this.minecraft.gui.setScreen(this.parent);
    }
}
