package com.g2806.radiante.client.gui;

import com.g2806.radiante.compat.VersionCompat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * A question or a notice in the settings screen's look: a dark panel in the middle of the screen with a title, some
 * text, room for a drawing of the screen's own and buttons. The panel is what makes the text readable: over the world
 * or the title screen's picture it was not.
 *
 * <p>The buttons are Minecraft's, so the keyboard, controllers and the narrator reach them as anywhere else.
 */
abstract class DialogScreen extends VersionCompat.DrawnScreen {

    private static final Identifier ICON =
        Identifier.fromNamespaceAndPath("radiante", "textures/gui/settings/icon.png");
    private static final int WIDTH = 300;
    private static final int PAD = 14;
    private static final int LINE = 11;

    private record Text(FormattedCharSequence line, int color) {
    }

    private record Choice(Component label, Runnable run) {
    }

    private final List<Text> texts = new ArrayList<>();
    private final List<Choice> choices = new ArrayList<>();
    private int room;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    /** Where the screen's own drawing goes (see {@link #room}). */
    protected int roomX;
    protected int roomY;
    protected int roomWidth;

    protected DialogScreen(Component title) {
        super(title);
    }

    /** Says what is asked, with {@link #say}, {@link #room} and {@link #choice}. */
    protected abstract void fill();

    protected void say(Component text) {
        say(text, Theme.TEXT);
    }

    protected void say(Component text, int color) {
        if (!this.texts.isEmpty()) {
            this.texts.add(new Text(FormattedCharSequence.EMPTY, color));
        }
        for (FormattedCharSequence line : this.font.split(text, this.panelWidth - PAD * 2)) {
            this.texts.add(new Text(line, color));
        }
    }

    /** Keeps this much height free under the text, for {@link #extractContents}. */
    protected void room(int height) {
        this.room = height;
    }

    /** A button; the first one is what most want. The others go in pairs under it. */
    protected void choice(Component label, Runnable run) {
        this.choices.add(new Choice(label, run));
    }

    @Override
    protected void init() {
        this.texts.clear();
        this.choices.clear();
        this.room = 0;
        this.panelWidth = Math.min(WIDTH, this.width - 16);
        fill();
        // The first alone on its row where it has an odd number with it, so that no row is half empty.
        int rows = (this.choices.size() + 1) / 2;
        int textHeight = this.texts.size() * LINE;
        int buttons = rows == 0 ? 0 : rows * 24 - 4;
        this.panelHeight = PAD + 24 + 10 + textHeight + this.room + (buttons == 0 ? 0 : 10 + buttons) + PAD;
        this.left = (this.width - this.panelWidth) / 2;
        this.top = Math.max(4, (this.height - this.panelHeight) / 2);
        this.roomX = this.left + PAD;
        this.roomWidth = this.panelWidth - PAD * 2;
        this.roomY = this.top + PAD + 34 + textHeight;

        int y = this.top + this.panelHeight - PAD - buttons;
        boolean firstAlone = this.choices.size() % 2 == 1;
        for (int i = 0; i < this.choices.size(); i++) {
            Choice choice = this.choices.get(i);
            boolean alone = firstAlone && i == 0;
            int column = firstAlone ? (i + 1) % 2 : i % 2;
            int half = (this.roomWidth - 4) / 2;
            addRenderableWidget(Button.builder(choice.label(), button -> choice.run().run())
                .bounds(alone ? this.roomX : this.roomX + column * (half + 4), y, alone ? this.roomWidth : half, 20)
                .build());
            if (alone || column == 1) {
                y += 24;
            }
        }
    }

    @Override
    protected void extractBehindWidgets(GuiGraphicsExtractor g) {
        int right = this.left + this.panelWidth;
        g.fill(this.left, this.top, right, this.top + this.panelHeight, 0xE8101212);
        g.fill(this.left, this.top, right, this.top + 2, Theme.ACCENT);
        int x = this.left + PAD;
        VersionCompat.blit(g, ICON, x, this.top + PAD, 0.0f, 0.0f, 24, 24, 24, 24);
        g.text(this.font, this.title.copy().withStyle(ChatFormatting.BOLD), x + 32, this.top + PAD + 8, Theme.TEXT);
        int y = this.top + PAD + 34;
        for (Text text : this.texts) {
            g.text(this.font, text.line(), x, y, text.color());
            y += LINE;
        }
    }
}
