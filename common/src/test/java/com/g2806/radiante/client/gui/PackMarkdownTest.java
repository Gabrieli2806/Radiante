package com.g2806.radiante.client.gui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.g2806.radiante.client.gui.PackMarkdown.Block;
import com.g2806.radiante.client.gui.PackMarkdown.Kind;
import com.g2806.radiante.client.gui.PackMarkdown.Span;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;

class PackMarkdownTest {

    private static Span plain(String text) {
        return new Span(text, false, false, false, null);
    }

    private static List<Kind> kinds(String text) {
        return PackMarkdown.parse(text).stream().map(Block::kind).toList();
    }

    @Test
    void blocks() {
        assertEquals(List.of(Kind.HEADING, Kind.PARAGRAPH, Kind.ITEM, Kind.ITEM, Kind.QUOTE, Kind.RULE, Kind.CODE,
            Kind.PICTURE), kinds("# Title\none\ntwo\n\n- a\n1. b\n> q\n\n---\n```\ncode\n```\n![shot](img/a.png)"));
        Block paragraph = PackMarkdown.parse("one\ntwo").get(0);
        assertEquals(List.of(plain("one two")), paragraph.spans());
        assertEquals("img/a.png", PackMarkdown.parse("![shot](img/a.png)").get(0).marker());
        assertEquals("1.", PackMarkdown.parse("1. b").get(0).marker());
        assertEquals(1, PackMarkdown.parse("- a\n  - b").get(1).level());
    }

    @Test
    void anItemOverSeveralLinesIsOne() {
        List<Block> blocks = PackMarkdown.parse("- first\n  goes on\n- second");
        assertEquals(2, blocks.size());
        assertEquals(List.of(plain("first"), plain(" "), plain("goes on")), blocks.get(0).spans());
    }

    @Test
    void styles() {
        assertEquals(List.of(plain("a "), new Span("b", true, false, false, null), plain(" "),
            new Span("c", false, true, false, null), plain(" "), new Span("d", false, false, true, null)),
            PackMarkdown.spans("a **b** *c* `d`"));
        assertEquals(List.of(new Span("both", true, true, false, null)), PackMarkdown.spans("***both***"));
    }

    @Test
    void whatIsNoStyleStaysAsWritten() {
        assertEquals(List.of(plain("radiante_pt_x 2 * 3 * 4")), PackMarkdown.spans("radiante_pt_x 2 * 3 * 4"));
        assertEquals(List.of(plain("*kept*")), PackMarkdown.spans("\\*kept\\*"));
        assertEquals("**open", String.join("", PackMarkdown.spans("**open").stream().map(Span::text).toList()));
    }

    @Test
    void links() {
        URI address = URI.create("https://example.com/a");
        assertEquals(List.of(new Span("here", false, false, false, address)),
            PackMarkdown.spans("[here](https://example.com/a)"));
        assertEquals(List.of(plain("see "), new Span("https://example.com/a", false, false, false, address), plain(".")),
            PackMarkdown.spans("see https://example.com/a."));
        // One that may not be followed leaves its words.
        assertNull(PackMarkdown.spans("[here](file:///C:/x.exe)").get(0).link());
    }

    @Test
    void tables() {
        List<Block> blocks = PackMarkdown.parse("| a | b |\n|---|:-:|\n| 1 | 2 |");
        assertEquals(List.of(Kind.ROW, Kind.ROW), blocks.stream().map(Block::kind).toList());
        assertEquals(1, blocks.get(0).level());
        assertEquals(List.of(plain("1"), plain("2")), blocks.get(1).spans());
    }

    @Test
    void oddTextNeverFails() {
        for (String text : new String[] {"", "*", "**", "***", "`", "[", "[a](", "![](", "|", "||", "#", "- ", "\\",
            "```\nopen", "_ _ _", "*a", "a**b*c**d*", "> ", "\u0000\u202E"}) {
            PackMarkdown.parse(text);
        }
        assertTrue(PackMarkdown.parse("x\n\n".repeat(5000)).size() <= 500);
    }

    @Test
    void aPicturesSizeIsReadFromItsHeader() {
        byte[] png = new byte[24];
        png[0] = (byte) 0x89;
        png[1] = 'P';
        png[2] = 'N';
        png[3] = 'G';
        png[19] = 100;
        png[23] = 50;
        assertArrayEquals(new int[] {100, 50}, PackMarkdown.pngSize(png));
        assertNull(PackMarkdown.pngSize(new byte[30]));
        assertNull(PackMarkdown.pngSize(null));
    }
}
