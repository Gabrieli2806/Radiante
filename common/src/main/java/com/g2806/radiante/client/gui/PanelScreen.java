package com.g2806.radiante.client.gui;

import com.g2806.radiante.compat.VersionCompat;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/**
 * A screen of two columns in the settings screen's look: on the left a list of cards to pick from, on the right
 * everything about the one picked with the buttons for it right there, and along the bottom what is done with the
 * list itself. Shader Packs and Presets are both this.
 *
 * <p>A screen gives the cards, what is said about the picked one ({@link #describe}) and the buttons; the layout, the
 * drawing, the scrolling and the input are here.
 */
abstract class PanelScreen extends VersionCompat.DrawnScreen {

    protected static final int ACCENT = Theme.ACCENT;
    protected static final int TEXT = Theme.TEXT;
    protected static final int TEXT_DIM = Theme.TEXT_DIM;
    protected static final int BAD = Theme.BAD;
    protected static final int GAP = Theme.GAP;
    protected static final int PAD = Theme.PAD;
    protected static final int BUTTON = Theme.BUTTON;
    protected static final Identifier ICON =
        Identifier.fromNamespaceAndPath("radiante", "textures/gui/settings/icon.png");

    /** A card's height, and the sides of the picture on it and beside the picked one's name. */
    private static final int CARD = 30;
    private static final int CARD_ICON = 24;
    private static final int PANEL_ICON = 32;
    /** The words on a button drawn in the accent colour. */
    private static final int ON_ACCENT = 0xFF0E1614;

    /** One of the list: its name, a line under it, and what it is at the right ("In use"); null for none. */
    protected record Card(Component title, Component line, int lineColor, Component badge, boolean dim) {
    }

    /**
     * A button: {@code main} is the one thing most came to do, drawn in the accent colour. {@code room} is the least
     * width kept for the label: one that changes when clicked stays where it is, under the mouse.
     */
    protected record Button(Component label, Component tooltip, Runnable run, boolean enabled, boolean main,
                            int color, int room) {
        Button(String key, String tooltipKey, Runnable run, boolean enabled, boolean main) {
            this(Component.translatable(key), tooltipKey == null ? null : Component.translatable(tooltipKey), run,
                enabled, main, TEXT, 0);
        }
    }

    private record Placed(Button button, int x, int y, int w) {
    }

    private final List<Placed> placed = new ArrayList<>();
    /** What is said about the picked card. */
    private PanelBody body;
    /** The link under the mouse, or null. */
    private URI hoveredLink;
    private List<Card> cards = List.of();
    private double scroll;
    private double panelScroll;
    private int describedCard = -1;

    // Where things are; see place().
    protected int top;
    protected int bottom;
    protected int listX;
    protected int listW;
    protected int panelX;
    protected int panelW;
    /** The list ends here: what comes under it says what the list is. */
    private int listBottom;
    private List<FormattedCharSequence> foot = List.of();
    /** What is said about the picked card is drawn between these two. */
    private int textTop;
    private int textBottom;

    protected PanelScreen(Component title) {
        super(title);
    }

    // ---- what a screen gives ----

    protected abstract List<Card> cards();

    /** The picked card's place in {@link #cards}, or -1. */
    protected abstract int picked();

    protected abstract void pick(int card);

    /** A second click on the picked card, or Enter: what its main button does. */
    protected abstract void use();

    /** The picture of a card, fitted into a square; a card of -1 is never asked for. */
    protected abstract void drawIcon(GuiGraphicsExtractor g, int card, int x, int y, int size);

    /** The line under the picked card's name in the panel. */
    protected abstract Component about(int card);

    /** Says about the picked card (or, with -1, about picking one) what there is to say, with {@link #say}. */
    protected abstract void describe(int card);

    protected abstract List<Button> panelButtons();

    /** The buttons along the bottom, from the left; Done is at the right of its own. */
    protected abstract List<Button> footButtons();

    /** What the list is, under it. */
    protected abstract Component listHint();

    /** What an empty list says. */
    protected Component emptyText() {
        return Component.empty();
    }

    /** A field that takes the place of the picked card's name while it is being typed; null for none. */
    protected EditBox nameField() {
        return null;
    }

    // ---- layout ----

    /** Lays out the columns; a screen's init() calls it before it adds its fields, and {@link #fill} after. */
    protected void place() {
        int margin = Math.max(8, this.width / 24);
        this.top = 36;
        this.bottom = this.height - 30;
        this.listX = margin;
        int total = this.width - margin * 2;
        this.listW = Math.max(140, Math.min(260, total * 2 / 5));
        this.panelX = this.listX + this.listW + GAP;
        this.panelW = total - this.listW - GAP;
    }

    /** Reads the cards and the buttons again and lays them out. */
    protected void fill() {
        this.cards = cards();
        this.foot = this.font.split(listHint(), this.listW - PAD * 2);
        this.listBottom = this.bottom - this.foot.size() * 10 - 8;
        this.scroll = clampScroll(this.scroll);

        this.placed.clear();
        int right = this.panelX + this.panelW - PAD;
        // The panel's buttons, in as many rows as they take, the last one along its foot.
        List<List<Placed>> rows = new ArrayList<>();
        int x = right + 1;
        for (Button button : panelButtons()) {
            int w = Math.max(button.room(), this.font.width(button.label())) + 16;
            if (rows.isEmpty() || x + w > right) {
                rows.add(new ArrayList<>());
                x = this.panelX + PAD;
            }
            rows.get(rows.size() - 1).add(new Placed(button, x, rows.size() - 1, w));
            x += w + 4;
        }
        int first = this.bottom - PAD - rows.size() * (BUTTON + 4) + 4;
        for (List<Placed> row : rows) {
            for (Placed at : row) {
                this.placed.add(new Placed(at.button(), at.x(), first + at.y() * (BUTTON + 4), at.w()));
            }
        }
        this.textTop = this.top + PAD + (picked() >= 0 ? PANEL_ICON + 8 : 0);
        this.textBottom = rows.isEmpty() ? this.bottom - 4 : first - 6;

        int y = this.height - 24;
        x = this.listX;
        for (Button button : footButtons()) {
            int w = this.font.width(button.label()) + 16;
            this.placed.add(new Placed(button, x, y, w));
            x += w + 4;
        }
        Button done = new Button("gui.done", null, this::onClose, true, false);
        int doneW = this.font.width(done.label()) + 16;
        this.placed.add(new Placed(done, this.panelX + this.panelW - doneW, y, doneW));

        if (this.describedCard != picked()) {
            this.describedCard = picked();
            this.panelScroll = 0.0;
        }
        this.body = new PanelBody(this.font, this.panelW - PAD * 2 - 2);
        describe(picked());
        this.panelScroll = clampPanel(this.panelScroll);
    }

    /** One more paragraph in the panel. */
    protected void say(Component text, int color) {
        this.body.paragraph(text, color);
    }

    /** What the panel says, for more than paragraphs. */
    protected PanelBody body() {
        return this.body;
    }

    private double clampScroll(double value) {
        return Math.max(0.0, Math.min(value, Math.max(0, this.cards.size() * CARD + 4 - (this.listBottom - this.top))));
    }

    private double clampPanel(double value) {
        return Math.max(0.0, Math.min(value, Math.max(0, this.body.height() - (this.textBottom - this.textTop))));
    }

    /** Scrolls the list so that the picked card is in view. */
    protected void showPicked() {
        int card = picked();
        if (card < 0) {
            return;
        }
        int view = this.listBottom - this.top - 4;
        if (card * CARD < this.scroll) {
            this.scroll = card * CARD;
        } else if ((card + 1) * CARD > this.scroll + view) {
            this.scroll = (card + 1) * CARD - view;
        }
        this.scroll = clampScroll(this.scroll);
    }

    // ---- input ----

    protected static boolean inside(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private void click() {
        AbstractWidget.playButtonClickSound(this.minecraft.getSoundManager());
    }

    private URI linkAt(double x, double y) {
        return !inside(x, y, this.panelX, this.textTop, this.panelW, this.textBottom - this.textTop) ? null
            : this.body.linkAt(x - this.panelX - PAD, y - this.textTop + (int) this.panelScroll);
    }

    private int cardAt(double x, double y) {
        if (!inside(x, y, this.listX, this.top + 2, this.listW, this.listBottom - this.top - 2)) {
            return -1;
        }
        int card = (int) ((y - this.top - 2 + this.scroll) / CARD);
        return card < this.cards.size() ? card : -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            return true;
        }
        for (Placed at : this.placed) {
            if (at.button().enabled() && inside(event.x(), event.y(), at.x(), at.y() - TouchMenu.reach() / 2, at.w(),
                BUTTON + TouchMenu.reach())) {
                click();
                at.button().run().run();
                return true;
            }
        }
        // The list and the text beside it may be dragged: what is pressed there acts once it is let go.
        boolean list = inside(event.x(), event.y(), this.listX, this.top, this.listW, this.listBottom - this.top);
        if (!list && !inside(event.x(), event.y(), this.panelX, this.textTop, this.panelW, this.textBottom - this.textTop)) {
            return false;
        }
        this.pressOnList = list;
        this.press.begin(event.x(), event.y(), list ? this.scroll : this.panelScroll, TouchMenu.nowMs());
        this.press.twice = doubleClick;
        return true;
    }

    private final TouchMenu.Press press = new TouchMenu.Press();
    private boolean pressOnList;

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (!this.press.down()) {
            return super.mouseDragged(event, dragX, dragY);
        }
        if (this.press.scrolls(event.y())) {
            if (this.pressOnList) {
                this.scroll = clampScroll(this.press.scrollAt(event.y()));
            } else {
                this.panelScroll = clampPanel(this.press.scrollAt(event.y()));
            }
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!this.press.down()) {
            return super.mouseReleased(event);
        }
        if (this.press.end()) {
            clickAt(this.press.x(), this.press.y(), this.press.twice);
        }
        return true;
    }

    private void clickAt(double x, double y, boolean doubleClick) {
        URI link = linkAt(x, y);
        if (link != null) {
            click();
            // Minecraft's own question, with the whole address in it: a pack is a stranger's.
            ConfirmLinkScreen.confirmLinkNow(this, link, false);
            return;
        }
        int card = cardAt(x, y);
        if (card < 0) {
            return;
        }
        click();
        this.setFocused(null);
        // Using one can compile the shaders anew, so a click only picks the card: a second one uses it.
        if (doubleClick && card == picked()) {
            use();
        } else {
            pick(card);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (inside(mouseX, mouseY, this.listX, this.top, this.listW, this.bottom - this.top)) {
            this.scroll = clampScroll(this.scroll - scrollY * CARD);
            return true;
        }
        if (inside(mouseX, mouseY, this.panelX, this.top, this.panelW, this.bottom - this.top)) {
            this.panelScroll = clampPanel(this.panelScroll - scrollY * 20.0);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /**
     * Up and Down move through the list (from a field at the top too), Enter or Space uses the picked card; read
     * through the event's own tests, as the settings screen does, so controller mods that press keys reach it.
     */
    @Override
    public boolean keyPressed(KeyEvent event) {
        if (nameField() == null && (event.isUp() || event.isDown()) && !this.cards.isEmpty()) {
            int card = picked();
            this.setFocused(null);
            pick(card < 0 ? 0 : Math.max(0, Math.min(this.cards.size() - 1, card + (event.isUp() ? -1 : 1))));
            return true;
        }
        // Space is typed into a field, so a selection key only counts with none in use.
        if (event.isSelection() && !(this.getFocused() instanceof EditBox)) {
            use();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    protected void setInitialFocus() {
        // The list, not a field: Enter works on the card in view straight away.
        if (nameField() != null) {
            this.setInitialFocus(nameField());
        }
    }

    // ---- drawing ----

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        VersionCompat.blit(g, ICON, this.listX, 10, 0.0f, 0.0f, 20, 20, 20, 20);
        g.text(this.font, this.title.copy().withStyle(ChatFormatting.BOLD), this.listX + 26, 16, TEXT);
        drawList(g, mouseX, mouseY);
        this.hoveredLink = linkAt(mouseX, mouseY);
        drawPanel(g);
        if (this.hoveredLink != null) {
            g.setTooltipForNextFrame(this.font.split(Component.literal(this.hoveredLink.toString()), 240), mouseX,
                mouseY);
        }
        for (Placed at : this.placed) {
            drawButton(g, at, mouseX, mouseY);
        }
    }

    private void drawList(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        g.fill(this.listX, this.top, this.listX + this.listW, this.bottom, Theme.PANEL);
        int y = this.listBottom + 4;
        for (FormattedCharSequence line : this.foot) {
            g.text(this.font, line, this.listX + PAD, y, Theme.HINT);
            y += 10;
        }
        if (this.cards.isEmpty()) {
            y = this.top + 14;
            for (FormattedCharSequence line : this.font.split(emptyText(), this.listW - PAD * 2)) {
                g.text(this.font, line, this.listX + PAD, y, TEXT_DIM);
                y += 10;
            }
            return;
        }
        g.enableScissor(this.listX, this.top, this.listX + this.listW, this.listBottom);
        int hovered = cardAt(mouseX, mouseY);
        int picked = picked();
        for (int i = 0; i < this.cards.size(); i++) {
            y = this.top + 2 + i * CARD - (int) this.scroll;
            if (y + CARD > this.top && y < this.listBottom) {
                drawCard(g, i, y, i == picked, i == hovered);
            }
        }
        g.disableScissor();
        scrollBar(g, this.listX + this.listW, this.top, this.listBottom, this.cards.size() * CARD + 4, this.scroll);
    }

    private void drawCard(GuiGraphicsExtractor g, int index, int y, boolean picked, boolean hovered) {
        Card card = this.cards.get(index);
        int left = this.listX + 3;
        int right = this.listX + this.listW - 5;
        if (picked) {
            g.fill(left, y, right, y + CARD - 2, Theme.PANEL_DARK);
            g.fill(left, y, left + 2, y + CARD - 2, ACCENT);
        } else if (hovered) {
            g.fill(left, y, right, y + CARD - 2, Theme.ROW_HOVER);
        }
        drawIcon(g, index, left + 5, y + 2, CARD_ICON);
        int x = left + 5 + CARD_ICON + 6;
        int end = right - 5;
        if (card.badge() != null) {
            int w = this.font.width(card.badge());
            g.text(this.font, card.badge(), end - w, y + 5, ACCENT);
            end -= w + 6;
        }
        g.text(this.font, cut(card.title(), end - x), x, y + 5, card.dim() ? TEXT_DIM : picked ? ACCENT : TEXT);
        if (card.line() != null) {
            g.text(this.font, cut(card.line(), right - 5 - x), x, y + 16, card.lineColor());
        }
    }

    private void drawPanel(GuiGraphicsExtractor g) {
        int picked = picked();
        EditBox field = nameField();
        int right = this.panelX + this.panelW;
        if (field == null) {
            g.fill(this.panelX, this.top, right, this.bottom, Theme.PANEL);
        } else {
            // Round the field, which is drawn before this.
            int fieldRight = field.getX() + field.getWidth();
            int fieldBottom = field.getY() + field.getHeight();
            g.fill(this.panelX, this.top, right, field.getY(), Theme.PANEL);
            g.fill(this.panelX, field.getY(), field.getX(), fieldBottom, Theme.PANEL);
            g.fill(fieldRight, field.getY(), right, fieldBottom, Theme.PANEL);
            g.fill(this.panelX, fieldBottom, right, this.bottom, Theme.PANEL);
        }
        if (picked >= 0 && picked < this.cards.size()) {
            int x = this.panelX + PAD;
            int y = this.top + PAD;
            drawIcon(g, picked, x, y, PANEL_ICON);
            if (field == null) {
                int room = this.panelW - PAD * 2 - PANEL_ICON - 8;
                g.text(this.font, cut(this.cards.get(picked).title().copy().withStyle(ChatFormatting.BOLD), room),
                    x + PANEL_ICON + 8, y + 6, ACCENT);
                g.text(this.font, cut(about(picked), room), x + PANEL_ICON + 8, y + 19, TEXT_DIM);
            }
        }
        g.enableScissor(this.panelX, this.textTop, right, this.textBottom);
        this.body.draw(g, this.panelX + PAD, this.textTop - (int) this.panelScroll, this.textTop, this.textBottom,
            this.hoveredLink);
        g.disableScissor();
        scrollBar(g, right, this.textTop, this.textBottom, this.body.height(), this.panelScroll);
    }

    private void drawButton(GuiGraphicsExtractor g, Placed at, int mouseX, int mouseY) {
        Button button = at.button();
        boolean over = inside(mouseX, mouseY, at.x(), at.y(), at.w(), BUTTON);
        boolean hover = over && button.enabled();
        boolean main = button.main() && button.enabled();
        g.fill(at.x(), at.y(), at.x() + at.w(), at.y() + BUTTON, main ? hover ? 0xFFB4F2DD : ACCENT
            : hover ? Theme.PANEL_DARK : at.y() >= this.bottom ? Theme.PANEL
            : button.enabled() ? 0x40FFFFFF : 0x18FFFFFF);
        if (hover && !main) {
            g.fill(at.x(), at.y() + BUTTON - 1, at.x() + at.w(), at.y() + BUTTON, ACCENT);
        }
        int textX = at.x() + (at.w() - this.font.width(button.label())) / 2;
        if (main) {
            g.text(this.font, button.label(), textX, at.y() + 4, ON_ACCENT, false);
        } else {
            // A button in a colour of its own (a warning) keeps it under the pointer.
            g.text(this.font, button.label(), textX, at.y() + 4, !button.enabled() ? Theme.HINT
                : hover && button.color() == TEXT ? ACCENT : button.color());
        }
        if (over && button.tooltip() != null) {
            g.setTooltipForNextFrame(this.font.split(button.tooltip(), 200), mouseX, mouseY);
        }
    }

    private static void scrollBar(GuiGraphicsExtractor g, int right, int top, int bottom, int content, double scroll) {
        int view = bottom - top;
        if (content <= view) {
            return;
        }
        int bar = Math.max(16, view * view / content);
        int y = top + (int) ((view - bar) * scroll / (content - view));
        g.fill(right - 2, y, right, y + bar, ACCENT);
    }

    /** A text cut to a width, with an ellipsis where it was. */
    private Component cut(Component text, int width) {
        if (this.font.width(text) <= width) {
            return text;
        }
        return Component.literal(this.font.plainSubstrByWidth(text.getString(),
            Math.max(0, width - this.font.width("…"))) + "…").withStyle(text.getStyle());
    }
}
