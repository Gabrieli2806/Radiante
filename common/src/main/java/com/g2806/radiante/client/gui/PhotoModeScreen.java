package com.g2806.radiante.client.gui;

import com.g2806.radiante.client.photo.PhotoCinema;
import com.g2806.radiante.client.photo.PhotoMode;
import com.g2806.radiante.client.photo.PhotoWatermark;
import com.g2806.radiante.compat.VersionCompat;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Photo Mode's screen: the live path-traced view, one panel on the right and a bar at the bottom.
 *
 * <p>The panel has a tab for each step of a photo: the camera, the scene, the frame and what is saved. It shows only
 * the controls that do something now (the blades once the lens is open), and nothing but the slider in hand while one
 * is dragged, so the picture it changes can be seen. The bar has what every photo needs, whatever the tab: the world
 * held still or not, how far the picture has come, and Save.
 *
 * <p>The player flies with WASD / Space / Shift, holds a mouse button to look round (the cursor is held where it was
 * pressed, as the game holds it while playing) and clicks in the world to pull focus.
 */
public final class PhotoModeScreen extends VersionCompat.DrawnScreen {

    public static final Component TITLE = Component.translatable("gui.radiante.photo.title");

    private static final String K = "gui.radiante.photo.";
    private static final int ACCENT = Theme.ACCENT;
    private static final int TEXT = Theme.TEXT;
    private static final int TEXT_DIM = Theme.TEXT_DIM;
    private static final int PANEL = Theme.PANEL;
    private static final int PANEL_DARK = Theme.PANEL_DARK;
    private static final int DISABLED = Theme.DISABLED;
    private static final int BUTTON_FILL = 0x90000000;

    private static final int MARGIN = 6;
    private static final int PAD = 6;
    private static final int TAB_H = 17;
    private static final int CHIP_H = 14;
    private static final int CHOICE_H = 15;
    private static final int SLIDER_H = 18;
    private static final int BAR_H = 16;
    /** The largest lens opening, in blocks. The slider is finest near zero, where a little changes most. */
    private static final float MAX_APERTURE = 0.40f;
    private static final float SHARP = 1.0e-4f;
    private static final long FOCUS_MARK_MILLIS = 900L;
    private static final long DOUBLE_CLICK_MILLIS = 300L;

    /** The steps of a photo. The one last open is open again the next time. */
    public enum Tab {
        CAMERA, SCENE, FRAME, SAVE;

        Component title() {
            return Component.translatable(K + "tab." + name().toLowerCase(Locale.ROOT));
        }
    }

    private static Tab tab = Tab.CAMERA;

    private final Screen parent;
    private boolean hudHidden;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private final List<Control> controls = new ArrayList<>();
    private final List<BarButton> bar = new ArrayList<>();
    private int barX;
    private int barY;
    private int barW;
    /** What decides which controls there are; laid out again when it changes. */
    private String laidOutFor = "";

    private Slider activeSlider;
    private Slider lastPressed;
    private long lastPressedMillis;

    private boolean viewportDragging;
    private boolean viewportMoved;
    /** Where the drag began, in the window's pixels: the cursor is put back there as it moves, and shown there after. */
    private double pressPixelX;
    private double pressPixelY;
    private double draggedDistance;

    private double focusMarkX;
    private double focusMarkY;
    private long focusMarkMillis;

    /** How fast samples come, for the time left. */
    private int rateSamples;
    private long rateMillis;
    private float samplesPerSecond;

    public PhotoModeScreen(Screen parent) {
        super(TITLE);
        this.parent = parent;
    }

    /** Opens Photo Mode when ray tracing is active in a world; returns false when unavailable. */
    public static boolean open(Minecraft minecraft, Screen parent) {
        if (!PhotoMode.enter(minecraft)) {
            return false;
        }
        minecraft.gui.setScreen(new PhotoModeScreen(parent));
        return true;
    }

    /** Shows a tab; also for scripts. */
    public void show(Tab chosen) {
        tab = chosen;
        this.laidOutFor = "";
    }

    @Override
    public boolean isPauseScreen() {
        // On a server, where Minecraft pauses for no screen, PhotoFreeze holds the world instead.
        return PhotoMode.isFrozen();
    }

    @Override
    protected boolean extractOwnBackground(GuiGraphicsExtractor graphics) {
        // Draw no blur or dirt backdrop so the live path-traced picture fills the viewport.
        return true;
    }

    // ---- the controls ----

    /** One control of the panel: where it is, and what the mouse does on it. */
    private abstract class Control {
        final int x;
        final int y;
        final int w;
        final int h;
        final String tip;

        Control(int x, int y, int w, int h, String tip) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.tip = tip;
        }

        boolean over(double mx, double my) {
            return inside(mx, my, this.x, this.y, this.w, this.h);
        }

        abstract void draw(GuiGraphicsExtractor g, boolean hover, int mouseX);

        abstract void press(double mx, boolean right);

        void scroll(int step) {
        }
    }

    private final class Slider extends Control {
        final Component label;
        final Supplier<Float> get;
        final Consumer<Float> set;
        final Supplier<Component> value;
        final Runnable standard;

        Slider(int x, int y, int w, String key, Supplier<Float> get, Consumer<Float> set, Supplier<Component> value,
            Runnable standard) {
            super(x, y, w, SLIDER_H, K + key + ".tooltip");
            this.label = Component.translatable(K + key);
            this.get = get;
            this.set = set;
            this.value = value;
            this.standard = standard;
        }

        @Override
        void draw(GuiGraphicsExtractor g, boolean hover, int mouseX) {
            boolean lit = hover || activeSlider == this;
            Component shown = this.value.get();
            g.text(font, this.label, this.x, this.y + 2, TEXT);
            g.text(font, shown, this.x + this.w - font.width(shown), this.y + 2, lit ? ACCENT : TEXT_DIM);
            int track = this.y + 13;
            int at = Math.round(this.w * Math.clamp(this.get.get(), 0.0f, 1.0f));
            g.fill(this.x, track, this.x + this.w, track + 2, PANEL_DARK);
            g.fill(this.x, track, this.x + at, track + 2, ACCENT);
            int knob = Math.clamp(this.x + at - 1, this.x, this.x + this.w - 3);
            g.fill(knob, track - 2, knob + 3, track + 4, lit ? TEXT : ACCENT);
        }

        void at(double mx) {
            this.set.accept(Math.clamp((float) ((mx - this.x) / Math.max(1, this.w)), 0.0f, 1.0f));
        }

        @Override
        void press(double mx, boolean right) {
            long now = System.currentTimeMillis();
            if (right || lastPressed == this && now - lastPressedMillis < DOUBLE_CLICK_MILLIS) {
                lastPressed = null;
                this.standard.run();
                return;
            }
            lastPressed = this;
            lastPressedMillis = now;
            activeSlider = this;
            at(mx);
        }

        @Override
        void scroll(int step) {
            this.set.accept(Math.clamp(this.get.get() + step * 0.01f, 0.0f, 1.0f));
        }
    }

    /** A value with an arrow on each side, as in the settings. */
    private final class Choice extends Control {
        final Component label;
        final Supplier<Component> value;
        final IntConsumer step;

        Choice(int x, int y, int w, String key, Supplier<Component> value, IntConsumer step) {
            super(x, y, w, CHOICE_H, K + key + ".tooltip");
            this.label = Component.translatable(K + key);
            this.value = value;
            this.step = step;
        }

        /** The arrow before the value: in one place for every value that fits in half the row, so it is not chased. */
        private int left() {
            int half = this.x + Math.max(this.w / 2, font.width(this.label) + 6);
            return Math.min(half, this.x + this.w - font.width(this.value.get()) - 18);
        }

        @Override
        void draw(GuiGraphicsExtractor g, boolean hover, int mouseX) {
            Component shown = this.value.get();
            int left = left();
            boolean back = hover && mouseX >= left - 2 && mouseX < left + 8;
            g.text(font, this.label, this.x, this.y + 4, TEXT);
            g.text(font, "‹", left, this.y + 4, back ? ACCENT : TEXT_DIM);
            int middle = (left + this.x + this.w - font.width(shown)) / 2;
            g.text(font, shown, middle, this.y + 4, hover ? ACCENT : TEXT_DIM);
            g.text(font, "›", this.x + this.w - 5, this.y + 4, hover && !back ? ACCENT : TEXT_DIM);
        }

        @Override
        void press(double mx, boolean right) {
            int left = left();
            this.step.accept(right || mx >= left - 2 && mx < left + 8 ? -1 : 1);
        }

        @Override
        void scroll(int step) {
            this.step.accept(-step);
        }
    }

    /** One of a group to pick from, lit while it is the one; or, with nothing to be lit by, a button. */
    private final class Chip extends Control {
        final Component label;
        final BooleanSupplier chosen;
        final Runnable pick;

        Chip(int x, int y, int w, Component label, String tip, BooleanSupplier chosen, Runnable pick) {
            super(x, y, w, CHIP_H, tip);
            this.label = label;
            this.chosen = chosen;
            this.pick = pick;
        }

        @Override
        void draw(GuiGraphicsExtractor g, boolean hover, int mouseX) {
            boolean on = this.chosen.getAsBoolean();
            g.fill(this.x, this.y, this.x + this.w, this.y + this.h, hover ? PANEL_DARK : BUTTON_FILL);
            if (on) {
                g.outline(this.x, this.y, this.w, this.h, ACCENT);
            }
            g.centeredText(font, fitted(this.label, this.w - 4), this.x + this.w / 2, this.y + 3,
                on || hover ? ACCENT : TEXT);
        }

        @Override
        void press(double mx, boolean right) {
            this.pick.run();
        }
    }

    private record BarButton(Supplier<Component> label, String tip, int x, int w, Runnable action,
                             BooleanSupplier enabled, boolean main) {
    }

    private Component fitted(Component text, int width) {
        if (this.font.width(text) <= width) {
            return text;
        }
        return Component.literal(this.font.plainSubstrByWidth(text.getString(), Math.max(0, width - 5)) + "…");
    }

    // ---- laying out ----

    @Override
    protected void init() {
        this.activeSlider = null;
        layOut();
    }

    private String layoutKey() {
        return tab + " " + (PhotoMode.apertureRadius() > SHARP) + " " + (PhotoMode.blades() >= 3) + " "
            + PhotoMode.isFrozen() + " " + PhotoMode.isCapturePending() + " " + PhotoMode.denoise();
    }

    private void layOut() {
        this.laidOutFor = layoutKey();
        this.controls.clear();
        this.panelW = Math.min(212, Math.max(196, this.width / 4));
        this.panelX = this.width - this.panelW - MARGIN;
        this.panelY = MARGIN;
        int x = this.panelX + PAD;
        int w = this.panelW - PAD * 2;
        int y = this.panelY + TAB_H + PAD;
        y = switch (tab) {
            case CAMERA -> cameraTab(x, y, w);
            case SCENE -> sceneTab(x, y, w);
            case FRAME -> frameTab(x, y, w);
            case SAVE -> saveTab(x, y, w);
        };
        this.panelH = y + PAD - 2 - this.panelY;
        layOutBar();
    }

    /** Chips in a grid, the last as wide as what is left of its row; the y under it. */
    private int chips(int x, int y, int w, int columns, List<Chip> made) {
        Chip last = made.removeLast();
        made.add(new Chip(last.x, last.y, x + w - last.x, last.label, last.tip, last.chosen, last.pick));
        this.controls.addAll(made);
        int rows = (made.size() + columns - 1) / columns;
        return y + rows * (CHIP_H + 2) + 3;
    }

    private Chip chip(int index, int columns, int x, int y, int w, Component label, String tip, BooleanSupplier chosen,
        Runnable pick) {
        int step = (w + 2) / columns;
        return new Chip(x + index % columns * step, y + index / columns * (CHIP_H + 2), step - 2, label, tip, chosen, pick);
    }

    private int cameraTab(int x, int y, int w) {
        List<Chip> looks = new ArrayList<>();
        for (PhotoCinema.Look look : PhotoCinema.Look.values()) {
            looks.add(chip(looks.size(), 3, x, y, w, Component.translatable(look.key()), K + "look.tooltip",
                () -> PhotoCinema.look() == look, () -> PhotoCinema.setLook(this.minecraft, look)));
        }
        looks.add(chip(looks.size(), 3, x, y, w, Component.translatable(K + "reset"), K + "reset.tooltip", () -> false,
            () -> PhotoMode.resetParameters(this.minecraft)));
        y = chips(x, y, w, 3, looks);

        this.controls.add(new Choice(x, y, w, "lens", () -> Component.literal(PhotoCinema.focalLabel()),
            PhotoCinema::cycleLens));
        y += CHOICE_H;
        this.controls.add(new Slider(x, y, w, "fov", () -> (PhotoMode.fovDegrees() - 15.0f) / 105.0f,
            t -> PhotoMode.setFovDegrees(15.0f + t * 105.0f),
            () -> Component.literal(Math.round(PhotoMode.fovDegrees()) + "°"),
            () -> PhotoMode.setFovDegrees(PhotoMode.initialFovDegrees())));
        y += SLIDER_H;
        this.controls.add(new Slider(x, y, w, "roll", () -> (PhotoMode.rollDegrees() + 45.0f) / 90.0f, t -> {
            // Level is easy to find again.
            float degrees = -45.0f + t * 90.0f;
            PhotoMode.setRollDegrees(Math.abs(degrees) < 0.8f ? 0.0f : degrees);
        }, () -> Component.literal(String.format(Locale.ROOT, "%+.1f°", PhotoMode.rollDegrees())),
            () -> PhotoMode.setRollDegrees(0.0f)));
        y += SLIDER_H;
        this.controls.add(new Slider(x, y, w, "exposure", () -> (PhotoMode.exposureBias() + 4.0f) / 8.0f,
            t -> PhotoMode.setExposureBias(-4.0f + t * 8.0f),
            () -> Component.literal(String.format(Locale.ROOT, "%+.2f EV", PhotoMode.exposureBias())),
            PhotoMode::resetExposure));
        y += SLIDER_H;
        this.controls.add(new Slider(x, y, w, "aperture",
            () -> (float) Math.sqrt(PhotoMode.apertureRadius() / MAX_APERTURE),
            t -> PhotoMode.setApertureRadius(t < 0.02f ? 0.0f : t * t * MAX_APERTURE),
            () -> PhotoMode.apertureRadius() <= SHARP ? Component.translatable(K + "aperture.pinhole")
                : Component.literal(Math.round(100.0 * Math.sqrt(PhotoMode.apertureRadius() / MAX_APERTURE)) + "%"),
            () -> PhotoMode.setApertureRadius(0.0f)));
        y += SLIDER_H;
        if (PhotoMode.apertureRadius() <= SHARP) {
            return y;
        }
        this.controls.add(new Slider(x, y, w, "focus_distance", () -> focusToNorm(PhotoMode.focusDistance()),
            t -> PhotoMode.setFocusDistance(normToFocus(t)),
            () -> Component.translatable(K + "blocks_value",
                String.format(Locale.ROOT, PhotoMode.focusDistance() < 10.0f ? "%.2f" : "%.1f", PhotoMode.focusDistance())),
            () -> PhotoMode.focusOnCentre(this.minecraft)));
        y += SLIDER_H;
        this.controls.add(new Choice(x, y, w, "blades", () -> PhotoMode.blades() < 3
            ? Component.translatable(K + "blades.round") : Component.translatable(K + "blades.count", PhotoMode.blades()),
            PhotoMode::cycleBlades));
        y += CHOICE_H;
        if (PhotoMode.blades() >= 3) {
            this.controls.add(new Slider(x, y, w, "blade_angle", () -> PhotoMode.bladeRotationDegrees() / 180.0f,
                t -> PhotoMode.setBladeRotationDegrees(t * 180.0f),
                () -> Component.literal(Math.round(PhotoMode.bladeRotationDegrees()) + "°"),
                () -> PhotoMode.setBladeRotationDegrees(0.0f)));
            y += SLIDER_H;
        }
        return y;
    }

    /** A time of day and a weather for the photo alone, on a server as well (PhotoCinema). */
    private int sceneTab(int x, int y, int w) {
        Minecraft game = Minecraft.getInstance();
        List<Chip> scenes = new ArrayList<>();
        scenes.add(chip(0, 2, x, y, w, Component.translatable(K + "scene.world"), K + "scene.world.tooltip",
            () -> !PhotoCinema.sceneChanged(), () -> PhotoCinema.resetScene(game)));
        for (PhotoCinema.Scene scene : PhotoCinema.Scene.values()) {
            scenes.add(chip(scenes.size(), 2, x, y, w, Component.translatable(scene.key()), K + "scene.tooltip",
                () -> PhotoCinema.scene() == scene, () -> PhotoCinema.setScene(game, scene)));
        }
        y = chips(x, y, w, 2, scenes);
        this.controls.add(new Slider(x, y, w, "time", () -> Math.max(0L, PhotoCinema.dayTime(game)) / 24000.0f, t -> {
            long ticks = Math.min(23999L, Math.round(t * 24000.0) / 50L * 50L);
            if (Math.abs(ticks - PhotoCinema.dayTime(game)) >= 50L) {
                PhotoCinema.setDayTime(game, ticks);
            }
        }, () -> Component.literal(PhotoCinema.clock(Math.max(0L, PhotoCinema.dayTime(game)))),
            () -> PhotoCinema.resetScene(game)));
        y += SLIDER_H;
        this.controls.add(new Choice(x, y, w, "weather", () -> Component.translatable(PhotoCinema.weatherKey(game)),
            step -> PhotoCinema.cycleWeather(game, step)));
        return y + CHOICE_H;
    }

    private int frameTab(int x, int y, int w) {
        List<Chip> frames = new ArrayList<>();
        for (int i = 0; i < PhotoCinema.frameCount(); i++) {
            int index = i;
            frames.add(chip(i, 4, x, y, w, Component.translatable(PhotoCinema.frame(i).label()), K + "frame.tooltip",
                () -> PhotoCinema.frame() == PhotoCinema.frame(index), () -> PhotoCinema.setFrame(index)));
        }
        y = chips(x, y, w, 4, frames);
        this.controls.add(new Choice(x, y, w, "guides",
            () -> Component.translatable(K + "guides." + PhotoCinema.guides().name().toLowerCase(Locale.ROOT)),
            PhotoCinema::cycleGuides));
        y += CHOICE_H;
        this.controls.add(new Choice(x, y, w, "logo", () -> Component.translatable(PhotoWatermark.corner().key()),
            PhotoWatermark::cycle));
        y += CHOICE_H;
        this.controls.add(new Choice(x, y, w, "hands",
            () -> Component.translatable(K + (PhotoMode.hideHands() ? "hands.hidden" : "hands.shown")),
            step -> PhotoMode.setHideHands(!PhotoMode.hideHands())));
        return y + CHOICE_H;
    }

    private int saveTab(int x, int y, int w) {
        List<Chip> samples = new ArrayList<>();
        for (int count : PhotoMode.TARGET_SAMPLE_PRESETS) {
            samples.add(chip(samples.size(), 4, x, y, w, Component.translatable(K + "samples." + count),
                K + "target_samples.tooltip", () -> PhotoMode.targetSamples() == count,
                () -> PhotoMode.setTargetSamples(count)));
        }
        y = chips(x, y, w, 4, samples);
        if (PhotoMode.denoise()) {
            // Without the denoiser there is no upscaler either: every pixel is traced already.
            this.controls.add(new Choice(x, y, w, "detail",
                () -> Component.translatable(K + "detail." + PhotoMode.detail().name().toLowerCase(Locale.ROOT)), step -> {
                    PhotoMode.Detail[] all = PhotoMode.Detail.values();
                    PhotoMode.setDetail(all[Math.floorMod(PhotoMode.detail().ordinal() + step, all.length)]);
                }));
            y += CHOICE_H;
        }
        this.controls.add(new Choice(x, y, w, "denoiser",
            () -> Component.translatable(K + (PhotoMode.denoise() ? "denoiser.on" : "denoiser.off")),
            step -> PhotoMode.setDenoise(!PhotoMode.denoise())));
        y += CHOICE_H;
        this.controls.add(new Choice(x, y, w, "format",
            () -> Component.translatable(K + "format." + PhotoMode.format().name().toLowerCase(Locale.ROOT)), step -> {
                PhotoMode.Format[] all = PhotoMode.Format.values();
                PhotoMode.setFormat(all[Math.floorMod(PhotoMode.format().ordinal() + step, all.length)]);
            }));
        y += CHOICE_H + 2;
        this.controls.add(new Chip(x, y, w, Component.translatable(K + "open_folder"), K + "open_folder.tooltip",
            () -> false, () -> VersionCompat.openFolder(
                Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots"))));
        return y + CHIP_H + 2;
    }

    /** What every photo needs, under the view: hold the world, save, hide the controls, leave. */
    private void layOutBar() {
        this.bar.clear();
        int room = this.panelX - MARGIN * 2;
        List<Object[]> wanted = new ArrayList<>();
        wanted.add(new Object[] {Component.translatable(K + (PhotoMode.isFrozen() ? "world.frozen" : "world.moving")),
            K + "world.tooltip", (Runnable) this::toggleFrozen, false});
        wanted.add(new Object[] {Component.translatable(K + (PhotoMode.isCapturePending() ? "cancel" : "save")),
            K + (PhotoMode.isCapturePending() ? "cancel.tooltip" : "save.tooltip"), (Runnable) this::save, true});
        wanted.add(new Object[] {Component.translatable(K + "hide_ui"), K + "hide_ui.tooltip",
            (Runnable) () -> this.hudHidden = true, false});
        wanted.add(new Object[] {Component.translatable("gui.done"), K + "done.tooltip", (Runnable) this::onClose, false});
        int total = total(wanted);
        if (total > room) {
            // Hiding the controls has its key, H.
            wanted.remove(2);
            total = total(wanted);
        }
        this.barW = Math.min(total, room);
        this.barX = MARGIN + (room - this.barW) / 2;
        this.barY = this.height - MARGIN - BAR_H;
        int x = this.barX;
        for (Object[] one : wanted) {
            Component label = (Component) one[0];
            boolean main = (Boolean) one[3];
            int w = this.font.width(label) + (main ? 24 : 12);
            BooleanSupplier enabled = one[1].equals(K + "world.tooltip")
                ? () -> !PhotoMode.isCapturePending() : () -> true;
            this.bar.add(new BarButton(() -> label, (String) one[1], x, w, (Runnable) one[2], enabled, main));
            x += w + 3;
        }
    }

    private int total(List<Object[]> wanted) {
        int total = -3;
        for (Object[] one : wanted) {
            total += this.font.width((Component) one[0]) + ((Boolean) one[3] ? 24 : 12) + 3;
        }
        return total;
    }

    private void toggleFrozen() {
        if (this.minecraft != null && !PhotoMode.isCapturePending()) {
            PhotoMode.setFrozen(this.minecraft, !PhotoMode.isFrozen());
        }
    }

    private void save() {
        if (this.minecraft == null) {
            return;
        }
        if (PhotoMode.isCapturePending()) {
            PhotoMode.cancelSave();
        } else {
            PhotoMode.save(this.minecraft);
        }
    }

    private static float focusToNorm(float dist) {
        float clamped = Math.clamp(dist, 0.25f, 128.0f);
        return (float) Math.sqrt((clamped - 0.25f) / (128.0f - 0.25f));
    }

    private static float normToFocus(float norm) {
        float t = Math.clamp(norm, 0.0f, 1.0f);
        return 0.25f + t * t * (128.0f - 0.25f);
    }

    public boolean allowsKeyboardMove() {
        // Nor while a photo is taken: the camera would leave it half done.
        return this.activeSlider == null && !PhotoMode.isCapturePending();
    }

    @Override
    public void tick() {
        super.tick();
        PhotoMode.pollStatus();
    }

    // ---- drawing ----

    /** The part of the screen inside the chosen frame (Photo Mode's Frame), as x, y, width, height. */
    private int[] frameRect() {
        float aspect = PhotoCinema.frame().aspect();
        float screen = (float) this.width / Math.max(1, this.height);
        if (!(aspect > 0.0f) || Math.abs(aspect - screen) < 0.01f) {
            return new int[] {0, 0, this.width, this.height};
        }
        if (aspect > screen) {
            int h = Math.round(this.width / aspect);
            return new int[] {0, (this.height - h) / 2, this.width, h};
        }
        int w = Math.round(this.height * aspect);
        return new int[] {(this.width - w) / 2, 0, w, this.height};
    }

    /** The frame's bars, as the saved photo is cut, and the composition guides inside it. */
    private void drawFrame(GuiGraphicsExtractor g, boolean guides) {
        int[] r = frameRect();
        int shade = 0xF0000000;
        if (r[1] > 0) {
            g.fill(0, 0, this.width, r[1], shade);
            g.fill(0, r[1] + r[3], this.width, this.height, shade);
        }
        if (r[0] > 0) {
            g.fill(0, 0, r[0], this.height, shade);
            g.fill(r[0] + r[2], 0, this.width, this.height, shade);
        }
        // The logo where the saved photo will have it (PhotoWatermark), with the controls hidden too: it is part of
        // the picture.
        if (PhotoWatermark.corner() != PhotoWatermark.Corner.OFF) {
            int[] at = PhotoWatermark.place(PhotoWatermark.corner(), r[2], r[3]);
            VersionCompat.blit(g, PhotoWatermark.TEXTURE, r[0] + at[0], r[1] + at[1], 0.0f, 0.0f, at[2], at[3],
                PhotoWatermark.TEXTURE_WIDTH, PhotoWatermark.TEXTURE_HEIGHT, PhotoWatermark.TEXTURE_WIDTH,
                PhotoWatermark.TEXTURE_HEIGHT);
        }
        if (!guides) {
            return;
        }
        int line = 0x70FFFFFF;
        int x = r[0];
        int y = r[1];
        int w = r[2];
        int h = r[3];
        switch (PhotoCinema.guides()) {
            case THIRDS -> {
                g.fill(x + w / 3, y, x + w / 3 + 1, y + h, line);
                g.fill(x + w * 2 / 3, y, x + w * 2 / 3 + 1, y + h, line);
                g.fill(x, y + h / 3, x + w, y + h / 3 + 1, line);
                g.fill(x, y + h * 2 / 3, x + w, y + h * 2 / 3 + 1, line);
            }
            case GOLDEN -> {
                float phi = 0.382f;
                g.fill(x + Math.round(w * phi), y, x + Math.round(w * phi) + 1, y + h, line);
                g.fill(x + Math.round(w * (1 - phi)), y, x + Math.round(w * (1 - phi)) + 1, y + h, line);
                g.fill(x, y + Math.round(h * phi), x + w, y + Math.round(h * phi) + 1, line);
                g.fill(x, y + Math.round(h * (1 - phi)), x + w, y + Math.round(h * (1 - phi)) + 1, line);
            }
            case CENTER -> {
                g.fill(x + w / 2 - 8, y + h / 2, x + w / 2 + 9, y + h / 2 + 1, line);
                g.fill(x + w / 2, y + h / 2 - 8, x + w / 2 + 1, y + h / 2 + 9, line);
                g.outline(x + w / 10, y + h / 10, w * 8 / 10, h * 8 / 10, 0x40FFFFFF);
            }
            case DIAGONALS -> {
                int steps = Math.max(w, h);
                for (int i = 0; i < steps; i += 2) {
                    int px = x + i * w / steps;
                    int py = y + i * h / steps;
                    g.fill(px, py, px + 1, py + 1, line);
                    g.fill(px, y + h - 1 - (py - y), px + 1, y + h - (py - y), line);
                }
            }
            default -> {
            }
        }
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        PhotoMode.pollStatus();
        measureRate();
        drawFrame(g, !this.hudHidden);
        drawFocusMark(g);
        if (this.hudHidden) {
            if (PhotoMode.isCapturePending()) {
                drawBanner(g, progress(), ACCENT);
            }
            return;
        }
        // Not under a slider in hand: it would jump as controls come and go.
        if (this.activeSlider == null && !this.laidOutFor.equals(layoutKey())) {
            layOut();
        }

        if (this.activeSlider != null) {
            // Only the slider in hand, so what it does can be seen.
            Slider s = this.activeSlider;
            g.fill(this.panelX, s.y - 3, this.panelX + this.panelW, s.y + s.h + 3, PANEL);
            s.draw(g, true, mouseX);
            return;
        }

        g.fill(this.panelX, this.panelY, this.panelX + this.panelW, this.panelY + this.panelH, PANEL);
        g.outline(this.panelX, this.panelY, this.panelW, this.panelH, 0x40FFFFFF);
        drawTabs(g, mouseX, mouseY);
        String tip = null;
        for (Control control : this.controls) {
            boolean hover = control.over(mouseX, mouseY);
            if (hover) {
                tip = control.tip;
            }
            control.draw(g, hover, mouseX);
        }
        String barTip = drawBar(g, mouseX, mouseY);
        drawTip(g, barTip != null ? barTip : tip, tip != null, mouseX, mouseY);

        if (PhotoMode.showsShareNotice()) {
            drawShareNotice(g);
        }
        String banner = PhotoMode.isCapturePending() ? "" : PhotoMode.activeBannerText();
        if (!banner.isEmpty()) {
            boolean failed = PhotoMode.didLastCaptureFail();
            drawBanner(g, Component.translatable(K + (failed ? "save_failed" : "saved"), banner),
                failed ? Theme.BAD : ACCENT);
        }
    }

    private int tabAt(double mx, double my) {
        if (!inside(mx, my, this.panelX, this.panelY, this.panelW, TAB_H)) {
            return -1;
        }
        return Math.min(Tab.values().length - 1, (int) ((mx - this.panelX) * Tab.values().length / this.panelW));
    }

    private void drawTabs(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int count = Tab.values().length;
        int hovered = tabAt(mouseX, mouseY);
        g.fill(this.panelX, this.panelY, this.panelX + this.panelW, this.panelY + TAB_H, PANEL_DARK);
        for (Tab one : Tab.values()) {
            int left = this.panelX + one.ordinal() * this.panelW / count;
            int right = this.panelX + (one.ordinal() + 1) * this.panelW / count;
            boolean open = one == tab;
            if (open) {
                g.fill(left, this.panelY + TAB_H - 1, right, this.panelY + TAB_H, ACCENT);
            }
            g.centeredText(this.font, fitted(one.title(), right - left - 4), (left + right) / 2, this.panelY + 5,
                open ? ACCENT : hovered == one.ordinal() ? TEXT : TEXT_DIM);
        }
    }

    /** The bar and, over it, how far the picture has come; the description of the button under the mouse. */
    private String drawBar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int target = Math.max(1, PhotoMode.progressTarget());
        float done = PhotoMode.isFrozen() ? Math.clamp((float) PhotoMode.sampleCount() / target, 0.0f, 1.0f) : 0.0f;
        int top = this.barY - 16;
        g.fill(this.barX - 4, top, this.barX + this.barW + 4, this.barY + BAR_H + 3, PANEL);
        g.outline(this.barX - 4, top, this.barW + 8, BAR_H + 19, 0x40FFFFFF);
        g.centeredText(this.font, fitted(progress(), this.barW), this.barX + this.barW / 2, top + 3,
            done >= 1.0f ? ACCENT : TEXT_DIM);
        g.fill(this.barX, this.barY - 3, this.barX + this.barW, this.barY - 1, PANEL_DARK);
        g.fill(this.barX, this.barY - 3, this.barX + Math.round(this.barW * done), this.barY - 1, ACCENT);
        String tip = null;
        for (BarButton button : this.bar) {
            boolean enabled = button.enabled().getAsBoolean();
            boolean over = inside(mouseX, mouseY, button.x(), this.barY, button.w(), BAR_H);
            if (over) {
                tip = button.tip();
            }
            boolean lit = over && enabled;
            int fill = button.main() && enabled ? ACCENT : lit ? PANEL_DARK : BUTTON_FILL;
            g.fill(button.x(), this.barY, button.x() + button.w(), this.barY + BAR_H, fill);
            if (lit) {
                g.outline(button.x(), this.barY, button.w(), BAR_H, button.main() ? TEXT : ACCENT);
            }
            Component label = button.label().get();
            int textX = button.x() + (button.w() - this.font.width(label)) / 2;
            if (button.main() && enabled) {
                g.text(this.font, label, textX, this.barY + 4, 0xFF10201A, false);
            } else {
                g.text(this.font, label, textX, this.barY + 4, !enabled ? DISABLED : lit ? ACCENT : TEXT);
            }
        }
        return tip;
    }

    /** How the picture stands, in words. */
    private Component progress() {
        if (!PhotoMode.isFrozen()) {
            return Component.translatable(K + "live");
        }
        int target = Math.max(1, PhotoMode.progressTarget());
        int current = Math.min(PhotoMode.sampleCount(), target);
        if (current >= target) {
            return Component.translatable(K + "ready");
        }
        int percent = current * 100 / target;
        if (current < 4 || this.samplesPerSecond < 0.5f) {
            return Component.translatable(K + "developing", percent);
        }
        int seconds = (int) Math.ceil((target - current) / this.samplesPerSecond);
        return Component.translatable(K + "developing_time", percent,
            seconds >= 60 ? seconds / 60 + ":" + String.format(Locale.ROOT, "%02d", seconds % 60) : seconds + " s");
    }

    private void measureRate() {
        int now = PhotoMode.sampleCount();
        long millis = System.currentTimeMillis();
        if (now < this.rateSamples || this.rateMillis == 0L) {
            this.rateSamples = now;
            this.rateMillis = millis;
        } else if (millis - this.rateMillis >= 500L) {
            float rate = (now - this.rateSamples) * 1000.0f / (millis - this.rateMillis);
            this.samplesPerSecond = this.samplesPerSecond < 0.5f ? rate : this.samplesPerSecond * 0.6f + rate * 0.4f;
            this.rateSamples = now;
            this.rateMillis = millis;
        }
    }

    /** What the control under the mouse does: under the panel, off the picture; where there is no room, at the mouse. */
    private void drawTip(GuiGraphicsExtractor g, String key, boolean ofPanel, int mouseX, int mouseY) {
        if (key == null) {
            if (!PhotoMode.showsShareNotice()) {
                drawHint(g);
            }
            return;
        }
        Component text = Component.translatable(key);
        var lines = this.font.split(text, this.panelW - PAD * 2);
        int h = lines.size() * 10 + 7;
        int y = this.panelY + this.panelH + 4;
        if (!ofPanel || y + h > this.height - MARGIN) {
            g.setTooltipForNextFrame(this.font.split(text, 200), mouseX, mouseY);
            return;
        }
        g.fill(this.panelX, y, this.panelX + this.panelW, y + h, PANEL);
        for (int i = 0; i < lines.size(); i++) {
            g.text(this.font, lines.get(i), this.panelX + PAD, y + 4 + i * 10, TEXT_DIM);
        }
    }

    /** The keys, under the panel while the mouse is on nothing. */
    private void drawHint(GuiGraphicsExtractor g) {
        var lines = this.font.split(Component.translatable(K + "controls_hint"), this.panelW - PAD * 2);
        int h = lines.size() * 10 + 7;
        int y = this.panelY + this.panelH + 4;
        if (y + h > this.height - MARGIN) {
            return;
        }
        g.fill(this.panelX, y, this.panelX + this.panelW, y + h, 0x70101212);
        for (int i = 0; i < lines.size(); i++) {
            g.text(this.font, lines.get(i), this.panelX + PAD, y + 4 + i * 10, Theme.HINT);
        }
    }

    /** Where the player clicked to focus: a frame that closes in on it, as a camera shows. */
    private void drawFocusMark(GuiGraphicsExtractor g) {
        long age = System.currentTimeMillis() - this.focusMarkMillis;
        if (age >= FOCUS_MARK_MILLIS) {
            return;
        }
        int half = 7 + Math.max(0, Math.round(8.0f * (1.0f - age / 200.0f)));
        g.outline((int) this.focusMarkX - half, (int) this.focusMarkY - half, half * 2, half * 2, ACCENT);
    }

    private void drawBanner(GuiGraphicsExtractor g, Component text, int color) {
        int room = this.hudHidden ? this.width : this.panelX - MARGIN;
        Component shown = fitted(text, room - 28);
        int w = this.font.width(shown) + 16;
        int x = (room - w) / 2;
        int y = 8;
        g.fill(x, y, x + w, y + 16, PANEL_DARK);
        g.outline(x, y, w, 16, color);
        g.text(this.font, shown, x + 8, y + 4, color);
    }

    /** On a server, before anything happens to them: the player's character is still in the world. */
    private void drawShareNotice(GuiGraphicsExtractor g) {
        int room = this.panelX - MARGIN;
        var lines = this.font.split(Component.translatable(K + "share_notice"), Math.min(440, room - 28));
        int w = 16;
        for (var line : lines) {
            w = Math.max(w, this.font.width(line) + 16);
        }
        int h = lines.size() * 10 + 7;
        int x = (room - w) / 2;
        int y = this.barY - 20 - h;
        g.fill(x, y, x + w, y + h, PANEL_DARK);
        g.outline(x, y, w, h, ACCENT);
        for (int i = 0; i < lines.size(); i++) {
            g.text(this.font, lines.get(i), x + 8, y + 4 + i * 10, TEXT);
        }
    }

    // ---- the mouse and the keys ----

    private boolean insidePanel(double x, double y) {
        return !this.hudHidden && (inside(x, y, this.panelX, this.panelY, this.panelW, this.panelH)
            || inside(x, y, this.barX - 4, this.barY - 16, this.barW + 8, BAR_H + 19));
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
        boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
        if (insidePanel(mx, my)) {
            int pickedTab = tabAt(mx, my);
            if (pickedTab >= 0) {
                show(Tab.values()[pickedTab]);
                return true;
            }
            for (Control control : this.controls) {
                if ((left || right) && !PhotoMode.isCapturePending() && control.over(mx, my)) {
                    control.press(mx, right);
                    return true;
                }
            }
            for (BarButton button : this.bar) {
                if (left && button.enabled().getAsBoolean() && inside(mx, my, button.x(), this.barY, button.w(), BAR_H)) {
                    button.action().run();
                    return true;
                }
            }
            return true;
        }

        if ((left || right) && !PhotoMode.isCapturePending()) {
            this.viewportDragging = true;
            this.viewportMoved = false;
            this.draggedDistance = 0.0;
            // The cursor is hidden and held where it was pressed while the view turns, as the game holds it while
            // playing: it used to run to the edge of the window, where the turn stopped, or out of it.
            if (this.minecraft != null) {
                var mouse = (com.g2806.radiante.mixin.gui.MouseHandlerAccessor) this.minecraft.mouseHandler;
                this.pressPixelX = mouse.radiante$x();
                this.pressPixelY = mouse.radiante$y();
                VersionCompat.showCursor(false);
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (this.activeSlider != null) {
            this.activeSlider.at(event.x());
            return true;
        }
        if (this.viewportDragging) {
            this.draggedDistance += Math.abs(dragX) + Math.abs(dragY);
            if (this.draggedDistance > 3.0) {
                this.viewportMoved = true;
            }
            float sensitivity = 0.22f * (PhotoMode.fovDegrees() / 70.0f);
            PhotoMode.rotateCamera((float) dragX * sensitivity, (float) dragY * sensitivity);
            if (this.minecraft != null) {
                VersionCompat.warpCursor(this.minecraft, this.pressPixelX, this.pressPixelY);
            }
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.activeSlider != null) {
            this.activeSlider = null;
            return true;
        }
        if (this.viewportDragging) {
            boolean clickedToFocus = !this.viewportMoved && event.button() == InputConstants.MOUSE_BUTTON_LEFT
                && this.minecraft != null;
            releaseView();
            if (clickedToFocus
                && PhotoMode.focusAtScreenPoint(this.minecraft, event.x(), event.y(), this.width, this.height)) {
                this.focusMarkX = event.x();
                this.focusMarkY = event.y();
                this.focusMarkMillis = System.currentTimeMillis();
            }
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0.0) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        if (PhotoMode.isCapturePending()) {
            return true;
        }
        if (insidePanel(mouseX, mouseY)) {
            for (Control control : this.controls) {
                if (control.over(mouseX, mouseY)) {
                    control.scroll(scrollY > 0.0 ? 1 : -1);
                    return true;
                }
            }
            return true;
        }
        if (VersionCompat.isKeyDown(InputConstants.KEY_LSHIFT) || VersionCompat.isKeyDown(InputConstants.KEY_RSHIFT)) {
            PhotoMode.setFovDegrees(PhotoMode.fovDegrees() - (float) scrollY * 2.5f);
        } else {
            PhotoMode.adjustMoveSpeed((float) scrollY);
        }
        return true;
    }

    /** The cursor shown again, where the drag began. */
    private void releaseView() {
        if (this.viewportDragging) {
            this.viewportDragging = false;
            VersionCompat.showCursor(true);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_H || event.key() == InputConstants.KEY_F1) {
            this.hudHidden = !this.hudHidden;
            return true;
        }
        if (event.key() == InputConstants.KEY_F) {
            toggleFrozen();
            return true;
        }
        if (event.key() == InputConstants.KEY_F2) {
            save();
            return true;
        }
        if (event.key() == InputConstants.KEY_TAB) {
            Tab[] all = Tab.values();
            show(all[(tab.ordinal() + 1) % all.length]);
            return true;
        }
        if (event.key() == InputConstants.KEY_R && !PhotoMode.isCapturePending() && !VersionCompat.isKeyDown(InputConstants.KEY_LCONTROL)) {
            PhotoMode.resetParameters(this.minecraft);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        PhotoMode.exit();
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    @Override
    public void removed() {
        releaseView();
        PhotoMode.exit();
        super.removed();
    }
}
