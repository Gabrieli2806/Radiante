package com.g2806.radiante.client.gui;

import com.g2806.radiante.client.download.UpscalerDownloads;
import com.g2806.radiante.client.download.UpscalerDownloads.Component;
import com.g2806.radiante.client.download.UpscalerDownloads.Progress;
import com.g2806.radiante.client.pipeline.Pipeline;
import com.g2806.radiante.client.pipeline.Presets;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/**
 * Asks before downloading DLSS or XeSS (see {@link UpscalerDownloads}), shows the download, and confirms deleting
 * one. On the title screen it offers the upscaler that suits the GPU; from the settings it is reached by choosing one
 * that is not downloaded yet. A download is watched to its end or cancelled; once it is there the upscaler is started
 * in the running game, and only where the graphics device lacks something it needs is a restart asked for.
 */
public class UpscalerDownloadScreen extends DialogScreen {

    public enum Mode {
        /** Offered on startup: download, not now, or never ask again. */
        OFFER,
        /** An installed one has a newer version: update, not now, or skip this version. */
        UPDATE,
        /** Chosen in the settings: download or cancel. */
        CONFIRM,
        /** Delete or cancel. */
        DELETE,
        /** Installed, but this device was made without something it needs: it works from the next start on. */
        RESTART,
        /** An update is there and goes in at the next start, as the old one is loaded. */
        UPDATED,
        /** Installed and usable: switch the pipeline to it, or keep the current one. */
        SWITCH
    }

    private static final int BAR_HEIGHT = 10;
    /** How often the speed is worked out again: more often it cannot be read. */
    private static final long SPEED_EVERY_NANOS = 500_000_000L;

    private final Screen parent;
    private final Component component;
    private Mode mode;
    private Progress progress;
    /** Whether the widgets are those of a running download. */
    private boolean laidOutRunning;
    /** What using it does, and what comes after deleting it; the settings screen has its own. */
    private Runnable use;
    private Runnable deleted;

    private long speedSince;
    private long speedFrom;
    private double bytesPerSecond;

    public UpscalerDownloadScreen(Screen parent, Component component, Mode mode) {
        super(net.minecraft.network.chat.Component.translatable("screen.radiante.download." + component.id + ".title"));
        this.parent = parent;
        this.component = component;
        this.mode = mode;
        this.progress = mode == Mode.CONFIRM || mode == Mode.OFFER || mode == Mode.UPDATE
            ? UpscalerDownloads.running(component) : null;
        this.use = () -> {
            Pipeline.switchToPresetMode(Pipeline.byDefault(presetOf(this.component), Pipeline.usesFlux()).key);
            Pipeline.savePipeline();
            BackgroundRebuild.open(this.minecraft, this.parent, true);
        };
        this.deleted = this::onClose;
    }

    UpscalerDownloadScreen whenUsed(Runnable use) {
        this.use = use;
        return this;
    }

    UpscalerDownloadScreen whenDeleted(Runnable deleted) {
        this.deleted = deleted;
        return this;
    }

    private static net.minecraft.network.chat.Component text(String key, Object... args) {
        return net.minecraft.network.chat.Component.translatable(key, args);
    }

    /** The pipeline that uses an upscaler. */
    public static Presets presetOf(Component component) {
        return component == Component.DLSS ? Presets.RT_DLSSRR : Presets.RT_NRD_XESS;
    }

    /**
     * Whether the active pipeline already runs this upscaler. DLSS counts with Ray Reconstruction off too: offering
     * to switch to DLSS there would only turn Ray Reconstruction back on.
     */
    public static boolean isInUse(Component component) {
        var active = Presets.byKey(Pipeline.INSTANCE.getActivePresetName());
        if (active == null) {
            return false;
        }
        return component == Component.DLSS ? active.usesDlss() : active == presetOf(component);
    }

    private boolean downloading() {
        return this.progress != null && !this.progress.finished;
    }

    @Override
    protected void fill() {
        this.laidOutRunning = downloading();
        if (this.progress != null) {
            if (this.progress.error != null) {
                say(text("screen.radiante.download.failed"), Theme.BAD);
                say(net.minecraft.network.chat.Component.literal(this.progress.error), Theme.TEXT_DIM);
                choice(text("screen.radiante.download.retry"), this::start);
                choice(text("gui.back"), this::onClose);
            } else {
                say(text("screen.radiante.download.from." + this.component.id), Theme.TEXT_DIM);
                room(BAR_HEIGHT + 30);
                choice(text("gui.cancel"), this::cancel);
            }
            return;
        }
        long megabytes = Math.round(this.component.downloadBytes / 1_000_000.0);
        String key = "screen.radiante.download." + this.component.id;
        switch (this.mode) {
            case OFFER, CONFIRM -> {
                say(text(UpscalerDownloads.isFromDriver(this.component) ? key + ".newest" : key + ".message", megabytes));
                choice(text("screen.radiante.download.start", megabytes), this::start);
                if (this.mode == Mode.CONFIRM) {
                    choice(text("gui.cancel"), this::onClose);
                } else {
                    choice(text("screen.radiante.download.later"), this::onClose);
                    choice(text("screen.radiante.download.never"), () -> {
                        UpscalerDownloads.setDeclined(this.component, true);
                        onClose();
                    });
                }
            }
            case UPDATE -> {
                say(text(key + ".update", this.component.version, megabytes));
                choice(text("screen.radiante.download.update", megabytes), this::start);
                choice(text("screen.radiante.download.later"), this::onClose);
                choice(text("screen.radiante.download.skip_update"), () -> {
                    UpscalerDownloads.skipUpdate(this.component);
                    onClose();
                });
            }
            case DELETE -> {
                say(text(this.component == Component.DLSS && UpscalerDownloads.driverHasDlss()
                    ? "screen.radiante.download.delete.driver" : "screen.radiante.download.delete.message"));
                choice(text("screen.radiante.download.delete"), this::delete);
                choice(text("gui.cancel"), this::onClose);
            }
            case SWITCH -> {
                say(text(key + ".switch"));
                choice(text("screen.radiante.download.switch.yes"), () -> {
                    UpscalerDownloads.clearSwitchOffer(this.component);
                    this.use.run();
                });
                choice(text("screen.radiante.download.switch.no"), () -> {
                    UpscalerDownloads.clearSwitchOffer(this.component);
                    onClose();
                });
            }
            case RESTART -> {
                say(text("screen.radiante.download.restart.message"));
                choice(text("options.radiante.restart.quit"), () -> this.minecraft.stop());
                choice(text("options.radiante.restart.later"), this::onClose);
            }
            case UPDATED -> {
                say(text("screen.radiante.download.updated"));
                choice(text("gui.done"), this::onClose);
            }
        }
    }

    // ---- what the buttons do ----

    private void start() {
        this.progress = UpscalerDownloads.start(this.component);
        this.speedSince = 0L;
        this.bytesPerSecond = 0.0;
        this.rebuildWidgets();
    }

    private void cancel() {
        UpscalerDownloads.cancel(this.component);
        this.progress = null;
        if (this.mode == Mode.CONFIRM) {
            onClose();
        } else {
            // Back to the question, which has more answers than "later".
            this.rebuildWidgets();
        }
    }

    private void delete() {
        // With a DLSS of the driver's the picture stays as it is, and comes from that one from the next start on.
        boolean inUse = isInUse(this.component)
            && !(this.component == Component.DLSS && UpscalerDownloads.driverHasDlss());
        UpscalerDownloads.delete(this.component);
        if (inUse) {
            // The pipeline of an upscaler that is gone becomes the best one there is without it.
            Pipeline.switchToPresetMode(Pipeline.byDefault(presetOf(this.component), Pipeline.usesFlux()).key);
            Pipeline.savePipeline();
            BackgroundRebuild.start();
        }
        this.deleted.run();
    }

    @Override
    public void tick() {
        if (!this.laidOutRunning || downloading()) {
            return;
        }
        if (this.progress != null && this.progress.error == null) {
            boolean staged = this.progress.staged;
            this.progress = null;
            // The driver's DLSS is drawing the picture: it cannot be swapped under it, so the new one waits as an update.
            this.mode = staged || isInUse(this.component) ? Mode.UPDATED : UpscalerDownloads.enableNow(this.component) ? Mode.SWITCH : Mode.RESTART;
        }
        this.rebuildWidgets();
    }

    // ---- the download ----

    private void measure(long done) {
        long now = System.nanoTime();
        if (this.speedSince == 0L || done < this.speedFrom) {
            this.speedSince = now;
            this.speedFrom = done;
        } else if (now - this.speedSince >= SPEED_EVERY_NANOS) {
            double speed = (done - this.speedFrom) / ((now - this.speedSince) / 1.0e9);
            // Evened out, or the time left jumps about.
            this.bytesPerSecond = this.bytesPerSecond == 0.0 ? speed : this.bytesPerSecond * 0.7 + speed * 0.3;
            this.speedSince = now;
            this.speedFrom = done;
        }
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Progress current = this.progress;
        if (current == null || current.finished) {
            return;
        }
        long done = current.done;
        measure(done);
        int x = this.roomX;
        int y = this.roomY + 10;
        int width = this.roomWidth;
        g.fill(x, y, x + width, y + BAR_HEIGHT, 0xFF2A302E);
        if (done == 0L) {
            // Nothing has come yet, or it is being looked for in Intel's archive: something moves all the same.
            int piece = width / 5;
            int at = (int) ((System.nanoTime() / 6_000_000L) % (width + piece)) - piece;
            g.fill(x + Math.max(0, at), y, x + Math.min(width, at + piece), y + BAR_HEIGHT, Theme.ACCENT);
            g.text(this.font, text("screen.radiante.download.connecting"), x, y + BAR_HEIGHT + 6, Theme.TEXT);
            return;
        }
        g.fill(x, y, x + Math.round(width * current.fraction()), y + BAR_HEIGHT, Theme.ACCENT);
        int textY = y + BAR_HEIGHT + 6;
        g.text(this.font, text("screen.radiante.download.progress", String.valueOf(done / 1_000_000),
            String.valueOf(current.total / 1_000_000), String.valueOf((int) (current.fraction() * 100.0f))), x, textY,
            Theme.TEXT);
        if (this.bytesPerSecond > 0.0) {
            long seconds = (long) Math.ceil((current.total - done) / this.bytesPerSecond);
            net.minecraft.network.chat.Component speed = text("screen.radiante.download.speed",
                String.format(java.util.Locale.ROOT, "%.1f", this.bytesPerSecond / 1.0e6),
                seconds >= 60 ? text("screen.radiante.download.minutes", String.valueOf((seconds + 59) / 60))
                    : text("screen.radiante.download.seconds", String.valueOf(seconds)));
            g.text(this.font, speed, x + width - this.font.width(speed), textY, Theme.TEXT_DIM);
        }
    }

    @Override
    public void onClose() {
        if (downloading()) {
            UpscalerDownloads.cancel(this.component);
        }
        this.minecraft.gui.setScreen(this.parent);
    }

    /** Esc does not throw away a download by accident: Cancel does. */
    @Override
    public boolean shouldCloseOnEsc() {
        return !downloading();
    }
}
