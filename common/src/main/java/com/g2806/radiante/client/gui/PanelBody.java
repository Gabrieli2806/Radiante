package com.g2806.radiante.client.gui;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;

/**
 * What a {@link PanelScreen} says about the picked card, laid out to a width: paragraphs, a table of facts, buttons
 * for links, and a page of Markdown ({@link PackMarkdown}) with its headings, lists, links and pictures. Laid out once
 * and drawn at any scroll; {@link #linkAt} says which link is under a point.
 */
final class PanelBody {

    static final int LINE = 10;
    private static final int CHIP = 14;
    private static final int CODE = 0xFFE8D8A0;
    private static final int LINK = 0xFF8FC8FF;
    private static final int BOX = 0x50000000;

    /** A picture of the pack's: its texture and its size in pixels. */
    record Picture(Identifier texture, int width, int height) {
    }

    /** Something at a place: a word, a button, a line, a picture. */
    private record Piece(int x, int y, int w, int h, Component text, int color, float scale, URI link, int fill,
                         Identifier texture) {
    }

    private final Font font;
    private final int width;
    private final List<Piece> pieces = new ArrayList<>();
    private int height;
    /** Set while words run on over lines. */
    private int cursor;

    PanelBody(Font font, int width) {
        this.font = font;
        this.width = width;
    }

    int height() {
        return this.height;
    }

    // ---- what can be said ----

    /** Space before the next thing, none at the top. */
    void gap(int size) {
        if (this.height > 0) {
            this.height += size;
        }
    }

    void paragraph(Component text, int color) {
        gap(6);
        // Texts with line breaks of their own: a report's lines, a description's.
        for (String line : text.getString().split("\n", -1)) {
            words(List.of(new PackMarkdown.Span(line, false, false, false, null)), 0, color, 1.0f);
        }
    }

    void rule() {
        gap(6);
        this.pieces.add(new Piece(0, this.height, this.width, 1, null, 0, 1.0f, null, 0x40FFFFFF, null));
        this.height += 1;
    }

    /** A row of a table: what it is about on the left, dim, and the rest beside it. */
    void fact(Component name, Component value, int column, int color) {
        gap(3);
        int top = this.height;
        this.pieces.add(new Piece(0, top, column, LINE, name, Theme.HINT, 1.0f, null, 0, null));
        for (String line : value.getString().split("\n", -1)) {
            words(List.of(new PackMarkdown.Span(line, false, false, false, null)), column, color, 1.0f);
        }
    }

    /** A button for a link, beside the last one while there is room. */
    void links(List<Component> names, List<URI> addresses) {
        if (names.isEmpty()) {
            return;
        }
        gap(6);
        int x = 0;
        for (int i = 0; i < names.size(); i++) {
            int w = this.font.width(names.get(i)) + 12;
            if (x > 0 && x + w > this.width) {
                x = 0;
                this.height += CHIP + 3;
            }
            this.pieces.add(new Piece(x, this.height, w, CHIP, names.get(i), LINK, 1.0f, addresses.get(i), 0x30FFFFFF,
                null));
            x += w + 3;
        }
        this.height += CHIP;
    }

    /** A page of Markdown; {@code pictures} finds the ones it names, or answers null. */
    void page(List<PackMarkdown.Block> blocks, Function<String, Picture> pictures) {
        PackMarkdown.Kind before = null;
        for (PackMarkdown.Block block : blocks) {
            boolean goesOn = block.kind() == before && before != PackMarkdown.Kind.PARAGRAPH
                && before != PackMarkdown.Kind.HEADING && before != PackMarkdown.Kind.PICTURE;
            switch (block.kind()) {
                case HEADING -> {
                    gap(10);
                    words(emphasised(block.spans()), 0, block.level() == 3 ? Theme.TEXT : Theme.ACCENT,
                        block.level() == 1 ? 1.5f : 1.0f);
                    if (block.level() == 2) {
                        this.pieces.add(new Piece(0, this.height, this.width, 1, null, 0, 1.0f, null, 0x30FFFFFF, null));
                        this.height += 1;
                    }
                }
                case PARAGRAPH -> {
                    gap(before == PackMarkdown.Kind.HEADING ? 3 : 6);
                    words(block.spans(), 0, Theme.TEXT, 1.0f);
                }
                case ITEM -> {
                    gap(goesOn || before == PackMarkdown.Kind.HEADING ? 2 : 5);
                    int indent = block.level() * 8;
                    int room = Math.max(8, this.font.width(block.marker()) + 5);
                    this.pieces.add(new Piece(indent, this.height, room, LINE, Component.literal(block.marker()),
                        Theme.ACCENT, 1.0f, null, 0, null));
                    words(block.spans(), indent + room, Theme.TEXT, 1.0f);
                }
                case QUOTE -> {
                    gap(goesOn ? 0 : 6);
                    int top = this.height;
                    words(block.spans(), 8, Theme.TEXT_DIM, 1.0f);
                    this.pieces.add(new Piece(0, top, 2, this.height - top, null, 0, 1.0f, null, Theme.ACCENT, null));
                }
                case CODE -> {
                    gap(goesOn ? 0 : 6);
                    int top = this.height;
                    int at = this.pieces.size();
                    words(block.spans(), 4, CODE, 1.0f);
                    // Under its words.
                    this.pieces.add(at, new Piece(0, top, this.width, this.height - top, null, 0, 1.0f, null, BOX, null));
                }
                case RULE -> rule();
                case PICTURE -> picture(block, pictures.apply(block.marker()));
                case ROW -> {
                    gap(goesOn ? 0 : 6);
                    row(block);
                }
            }
            before = block.kind();
        }
    }

    private static List<PackMarkdown.Span> emphasised(List<PackMarkdown.Span> spans) {
        return spans.stream().map(span -> new PackMarkdown.Span(span.text(), true, span.italic(), span.code(),
            span.link())).toList();
    }

    private void picture(PackMarkdown.Block block, Picture picture) {
        gap(6);
        if (picture == null) {
            words(block.spans(), 0, Theme.TEXT_DIM, 1.0f);
            return;
        }
        // As wide as the panel, never larger than it was made: a small one would come out blurred.
        int w = Math.min(this.width, picture.width());
        int h = Math.max(1, Math.round(picture.height() * (w / (float) picture.width())));
        this.pieces.add(new Piece((this.width - w) / 2, this.height, w, h, null, 0, 1.0f, null, 0, picture.texture()));
        this.height += h;
    }

    private void row(PackMarkdown.Block row) {
        int cells = Math.max(1, row.spans().size());
        int cell = this.width / cells;
        int top = this.height;
        int at = this.pieces.size();
        int bottom = top;
        for (int i = 0; i < cells && i < row.spans().size(); i++) {
            this.height = top + 2;
            PackMarkdown.Span span = row.spans().get(i);
            words(List.of(new PackMarkdown.Span(span.text(), row.level() == 1, false, false, span.link())), i * cell + 3,
                row.level() == 1 ? Theme.ACCENT : Theme.TEXT, 1.0f, (i + 1) * cell - 3);
            bottom = Math.max(bottom, this.height);
        }
        this.height = bottom + 1;
        this.pieces.add(at, new Piece(0, top, this.width, this.height - top, null, 0, 1.0f, null,
            row.level() == 1 ? BOX : 0x18FFFFFF, null));
    }

    // ---- words ----

    private void words(List<PackMarkdown.Span> spans, int indent, int color, float scale) {
        words(spans, indent, color, scale, this.width);
    }

    /** Lays words out from an indent to a right edge, on as many lines as they take. */
    private void words(List<PackMarkdown.Span> spans, int indent, int color, float scale, int right) {
        int line = Math.round(LINE * scale);
        this.cursor = indent;
        for (PackMarkdown.Span span : spans) {
            int ink = span.link() != null ? LINK : span.code() ? CODE : color;
            for (String word : span.text().split("(?<=\\s)|(?=\\s)")) {
                boolean space = word.isBlank();
                if (word.isEmpty() || (space && this.cursor == indent && !span.code())) {
                    continue;
                }
                MutableComponent text = styled(word, span);
                int w = Math.round(this.font.width(text) * scale);
                if (this.cursor + w > right && !space) {
                    if (this.cursor > indent) {
                        this.cursor = indent;
                        this.height += line;
                    }
                    // Longer than a line of its own: an address, or a language that has no spaces.
                    while (w > right - indent && word.length() > 1) {
                        String fits = this.font.plainSubstrByWidth(word, Math.max(8, (int) ((right - indent) / scale)
                            - (span.bold() ? word.length() / 8 : 0)));
                        if (fits.isEmpty() || fits.length() == word.length()) {
                            break;
                        }
                        place(styled(fits, span), indent, right - indent, line, ink, scale, span.link());
                        this.height += line;
                        word = word.substring(fits.length());
                        text = styled(word, span);
                        w = Math.round(this.font.width(text) * scale);
                    }
                }
                if (!space || span.link() != null) {
                    place(text, this.cursor, w, line, ink, scale, span.link());
                }
                this.cursor += w;
            }
        }
        this.height += line;
    }

    private void place(Component text, int x, int w, int line, int color, float scale, URI link) {
        this.pieces.add(new Piece(x, this.height, w, line, text, color, scale, link, 0, null));
    }

    private static MutableComponent styled(String word, PackMarkdown.Span span) {
        MutableComponent text = Component.literal(word);
        if (span.bold()) {
            text.withStyle(ChatFormatting.BOLD);
        }
        if (span.italic()) {
            text.withStyle(ChatFormatting.ITALIC);
        }
        if (span.link() != null) {
            text.withStyle(ChatFormatting.UNDERLINE);
        }
        return text;
    }

    // ---- drawing ----

    /** Draws what is between two heights of the screen, its top at {@code y}; the caller cuts it off there. */
    void draw(GuiGraphicsExtractor g, int x, int y, int from, int to, URI hovered) {
        for (Piece piece : this.pieces) {
            int px = x + piece.x();
            int py = y + piece.y();
            if (py + piece.h() < from || py > to) {
                continue;
            }
            boolean lit = piece.link() != null && piece.link().equals(hovered);
            if (piece.fill() != 0) {
                g.fill(px, py, px + piece.w(), py + piece.h(), lit ? 0x60FFFFFF : piece.fill());
            }
            if (piece.texture() != null) {
                g.blit(piece.texture(), px, py, px + piece.w(), py + piece.h(), 0.0f, 1.0f, 0.0f, 1.0f);
            }
            if (piece.text() == null) {
                continue;
            }
            int color = lit ? Theme.ACCENT : piece.color();
            if (piece.fill() != 0) {
                g.text(this.font, piece.text(), px + 6, py + 3, color);
            } else if (piece.scale() == 1.0f) {
                g.text(this.font, piece.text(), px, py, color);
            } else {
                g.pose().pushMatrix();
                g.pose().translate(px, py);
                g.pose().scale(piece.scale(), piece.scale());
                g.text(this.font, piece.text(), 0, 0, color);
                g.pose().popMatrix();
            }
        }
    }

    /** The link at a point of the body, or null. */
    URI linkAt(double x, double y) {
        for (Piece piece : this.pieces) {
            if (piece.link() != null && x >= piece.x() && x < piece.x() + piece.w() && y >= piece.y()
                && y < piece.y() + piece.h()) {
                return piece.link();
            }
        }
        return null;
    }
}
