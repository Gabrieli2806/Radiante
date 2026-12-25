package com.g2806.radiante.client.gui;

import com.g2806.radiante.client.pipeline.ShaderPackInfo;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the part of Markdown a shader pack's {@code about.md} may use: headings, paragraphs, bold, italics,
 * {@code code}, lists, quotes, rules, code blocks, tables, links and pictures of the pack's own. What it does not know
 * is shown as it was written. Only text comes out of it, no game classes, so it is unit tested
 * ({@code PackMarkdownTest}); {@link PanelScreen} draws it.
 */
final class PackMarkdown {

    /** A run of text in one style; {@code link} null for none. */
    record Span(String text, boolean bold, boolean italic, boolean code, URI link) {
    }

    enum Kind {
        /** {@code level} is 1 to 3. */
        HEADING,
        PARAGRAPH,
        /** {@code level} is how deep it is, from 0; {@code marker} its bullet or number. */
        ITEM,
        QUOTE,
        /** One line of a code block. */
        CODE,
        RULE,
        /** {@code marker} is the picture's path in the pack, the text what to say without it. */
        PICTURE,
        /** A row of a table: each cell's text is a span, {@code level} 1 for the heading. */
        ROW
    }

    record Block(Kind kind, int level, String marker, List<Span> spans) {
    }

    private static final int MOST_BLOCKS = 500;
    private static final int LONGEST_LINE = 4000;

    private static final Pattern HEADING = Pattern.compile("(#{1,6})\\s+(.*?)\\s*#*");
    private static final Pattern ITEM = Pattern.compile("(\\s*)([-*+]|\\d{1,3}[.)])\\s+(.*)");
    private static final Pattern RULE = Pattern.compile("\\s*([-*_])(\\s*\\1){2,}\\s*");
    private static final Pattern PICTURE = Pattern.compile("\\s*!\\[([^\\]]*)]\\(\\s*<?([^)\\s>]+)>?[^)]*\\)\\s*");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]+)]\\(\\s*<?([^)\\s>]+)>?[^)]*\\)");
    private static final Pattern ADDRESS = Pattern.compile("https://[^\\s<>)\\]]+[^\\s<>)\\].,;:!?'\"]");

    private PackMarkdown() {
    }

    static List<Block> parse(String text) {
        List<Block> blocks = new ArrayList<>();
        StringBuilder paragraph = new StringBuilder();
        boolean code = false;
        String cleaned = text.replaceAll("(?s)<!--.*?-->", "").replace("\t", "    ");
        for (String raw : cleaned.split("\\R", -1)) {
            if (blocks.size() >= MOST_BLOCKS) {
                break;
            }
            // Formatting codes would leak out of the page, and invisible characters hide what is there.
            String line = raw.replaceAll("[\\p{Cntrl}\\p{Cf}§]", "");
            if (line.length() > LONGEST_LINE) {
                line = line.substring(0, LONGEST_LINE);
            }
            String trimmed = line.strip();
            if (trimmed.startsWith("```")) {
                flush(blocks, paragraph);
                code = !code;
                continue;
            }
            if (code) {
                blocks.add(new Block(Kind.CODE, 0, null, List.of(new Span(line, false, false, true, null))));
                continue;
            }
            if (trimmed.isEmpty()) {
                flush(blocks, paragraph);
                continue;
            }
            Matcher heading = HEADING.matcher(trimmed);
            Matcher item = ITEM.matcher(line);
            Matcher picture = PICTURE.matcher(line);
            if (heading.matches()) {
                flush(blocks, paragraph);
                blocks.add(new Block(Kind.HEADING, Math.min(3, heading.group(1).length()), null,
                    spans(heading.group(2))));
            } else if (RULE.matcher(line).matches()) {
                flush(blocks, paragraph);
                blocks.add(new Block(Kind.RULE, 0, null, List.of()));
            } else if (picture.matches()) {
                flush(blocks, paragraph);
                String said = picture.group(1).isBlank() ? picture.group(2) : picture.group(1);
                blocks.add(new Block(Kind.PICTURE, 0, picture.group(2),
                    List.of(new Span(said, false, true, false, null))));
            } else if (item.matches()) {
                flush(blocks, paragraph);
                String marker = Character.isDigit(item.group(2).charAt(0)) ? item.group(2) : "•";
                blocks.add(new Block(Kind.ITEM, Math.min(3, item.group(1).length() / 2), marker,
                    spans(item.group(3))));
            } else if (trimmed.startsWith(">")) {
                flush(blocks, paragraph);
                blocks.add(new Block(Kind.QUOTE, 0, null, spans(trimmed.substring(1).strip())));
            } else if (trimmed.startsWith("|") && trimmed.length() > 1) {
                flush(blocks, paragraph);
                row(blocks, trimmed);
            } else if (paragraph.isEmpty() && line.startsWith("  ") && !blocks.isEmpty()
                && blocks.get(blocks.size() - 1).kind() == Kind.ITEM) {
                // The rest of an item written over several lines.
                Block last = blocks.remove(blocks.size() - 1);
                List<Span> joined = new ArrayList<>(last.spans());
                joined.add(new Span(" ", false, false, false, null));
                joined.addAll(spans(trimmed));
                blocks.add(new Block(Kind.ITEM, last.level(), last.marker(), List.copyOf(joined)));
            } else {
                // Lines of one paragraph run on, as in any Markdown; two spaces or a backslash at the end break it.
                paragraph.append(paragraph.isEmpty() ? "" : " ").append(trimmed);
                if (raw.endsWith("  ") || trimmed.endsWith("\\")) {
                    if (trimmed.endsWith("\\")) {
                        paragraph.setLength(paragraph.length() - 1);
                    }
                    flush(blocks, paragraph);
                }
            }
        }
        flush(blocks, paragraph);
        return List.copyOf(blocks);
    }

    private static void flush(List<Block> blocks, StringBuilder paragraph) {
        if (!paragraph.isEmpty()) {
            blocks.add(new Block(Kind.PARAGRAPH, 0, null, spans(paragraph.toString())));
            paragraph.setLength(0);
        }
    }

    private static void row(List<Block> blocks, String line) {
        String inner = line.substring(1, line.endsWith("|") ? line.length() - 1 : line.length());
        String[] cells = inner.split("(?<!\\\\)\\|", -1);
        boolean under = true;
        for (String cell : cells) {
            under &= cell.strip().matches(":?-+:?");
        }
        if (under) {
            // The line under a table's heading: the row before it is that heading.
            if (!blocks.isEmpty() && blocks.get(blocks.size() - 1).kind() == Kind.ROW) {
                Block heading = blocks.remove(blocks.size() - 1);
                blocks.add(new Block(Kind.ROW, 1, null, heading.spans()));
            }
            return;
        }
        List<Span> spans = new ArrayList<>();
        for (String cell : cells) {
            // A cell is one text: the styles inside it are taken off, a link that is all of it stays.
            List<Span> inside = spans(cell.strip().replace("\\|", "|"));
            StringBuilder said = new StringBuilder();
            inside.forEach(span -> said.append(span.text()));
            spans.add(new Span(said.toString(), false, false, false, inside.size() == 1 ? inside.get(0).link() : null));
        }
        blocks.add(new Block(Kind.ROW, 0, null, List.copyOf(spans)));
    }

    /** A PNG's width and height from its header, before anything of it is unpacked; null for anything else. */
    static int[] pngSize(byte[] file) {
        if (file == null || file.length < 24 || file[0] != (byte) 0x89 || file[1] != 'P' || file[2] != 'N'
            || file[3] != 'G') {
            return null;
        }
        java.nio.ByteBuffer header = java.nio.ByteBuffer.wrap(file);
        int width = header.getInt(16);
        int height = header.getInt(20);
        return width > 0 && height > 0 ? new int[] {width, height} : null;
    }

    static List<Span> spans(String text) {
        List<Span> spans = new ArrayList<>();
        inline(text, false, false, null, spans);
        return List.copyOf(spans);
    }

    private static void inline(String text, boolean bold, boolean italic, URI link, List<Span> out) {
        StringBuilder plain = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length() && "\\`*_[]()#+-.!>|".indexOf(text.charAt(i + 1)) >= 0) {
                plain.append(text.charAt(i + 1));
                i += 2;
                continue;
            }
            if (c == '`') {
                int end = text.indexOf('`', i + 1);
                if (end > i + 1) {
                    add(out, plain, bold, italic, link);
                    out.add(new Span(text.substring(i + 1, end), bold, italic, true, link));
                    i = end + 1;
                    continue;
                }
            }
            if (c == '*' || c == '_') {
                boolean two = i + 1 < text.length() && text.charAt(i + 1) == c;
                String mark = two ? "" + c + c : "" + c;
                int start = i + mark.length();
                // An underscore inside a word is a name (radiante_pt), not a style.
                boolean inWord = c == '_' && i > 0 && Character.isLetterOrDigit(text.charAt(i - 1));
                int end = inWord || start >= text.length() || text.charAt(start) == ' ' ? -1 : closing(text, mark, start);
                if (end > start) {
                    add(out, plain, bold, italic, link);
                    inline(text.substring(start, end), bold || two, italic || !two, link, out);
                    i = end + mark.length();
                    continue;
                }
                plain.append(mark);
                i = start;
                continue;
            }
            if (link == null && c == '[') {
                Matcher found = LINK.matcher(text).region(i, text.length());
                if (found.lookingAt()) {
                    add(out, plain, bold, italic, null);
                    // An address that may not be followed leaves its words.
                    inline(found.group(1), bold, italic, ShaderPackInfo.address(found.group(2)), out);
                    i = found.end();
                    continue;
                }
            }
            if (link == null && c == 'h') {
                Matcher found = ADDRESS.matcher(text).region(i, text.length());
                URI address = found.lookingAt() ? ShaderPackInfo.address(found.group()) : null;
                if (address != null) {
                    add(out, plain, bold, italic, null);
                    out.add(new Span(found.group(), bold, italic, false, address));
                    i = found.end();
                    continue;
                }
            }
            plain.append(c);
            i++;
        }
        add(out, plain, bold, italic, link);
    }

    /** Where a style ends: its mark again, not after a space, and for a single one not half of a double. */
    private static int closing(String text, String mark, int from) {
        for (int at = text.indexOf(mark, from + 1); at >= 0; at = text.indexOf(mark, at + 1)) {
            if (text.charAt(at - 1) == ' ' || text.charAt(at - 1) == '\\') {
                continue;
            }
            if (mark.length() == 1 && at + 1 < text.length() && text.charAt(at + 1) == mark.charAt(0)) {
                at++;
                continue;
            }
            if (mark.length() == 2 && at + 2 < text.length() && text.charAt(at + 2) == mark.charAt(0)) {
                // Three in a row: the inner style's end comes first.
                return at + 1;
            }
            return at;
        }
        return -1;
    }

    private static void add(List<Span> out, StringBuilder plain, boolean bold, boolean italic, URI link) {
        if (!plain.isEmpty()) {
            out.add(new Span(plain.toString(), bold, italic, false, link));
            plain.setLength(0);
        }
    }
}
