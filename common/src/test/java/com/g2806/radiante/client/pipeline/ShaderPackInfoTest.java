package com.g2806.radiante.client.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Test;

class ShaderPackInfoTest {

    private static ShaderPackInfo parse(String manifest) {
        return ShaderPackInfo.parse(JsonParser.parseString(manifest).getAsJsonObject());
    }

    @Test
    void aPackThatSaysNothingIsFine() {
        assertEquals(ShaderPackInfo.NONE, parse("{}"));
        assertEquals(ShaderPackInfo.NONE, ShaderPackInfo.parse(null));
    }

    @Test
    void authorsMayHaveRoles() {
        ShaderPackInfo info = parse("{\"authors\": [\"Ana\", {\"name\": \"Luis\", \"role\": \"Clouds\"}, {\"role\": \"?\"}]}");
        assertEquals(List.of(new ShaderPackInfo.Author("Ana", null), new ShaderPackInfo.Author("Luis", "Clouds")),
            info.authors());
        assertEquals("Ana, Luis", info.authorNames());
        assertEquals(1, info.warnings().size());
        assertEquals("G2806", parse("{\"author\": \"G2806\"}").authorNames());
    }

    @Test
    void linksAreOrderedAndNamed() {
        ShaderPackInfo info = parse("{\"links\": {\"Modrinth\": \"https://modrinth.com/x\", "
            + "\"Discord\": \"https://discord.gg/x\", \"homepage\": \"https://example.com\"}}");
        assertEquals(List.of("homepage", "discord", "Modrinth"),
            info.links().stream().map(ShaderPackInfo.Link::kind).toList());
        assertTrue(info.warnings().isEmpty());
    }

    @Test
    void onlyPlainHttpsAddressesAreTaken() {
        assertNotNull(ShaderPackInfo.address("https://discord.gg/abc?x=1#y"));
        for (String bad : new String[] {"http://example.com", "file:///C:/x.exe", "javascript:alert(1)", "example.com",
            "https://discord.gg@evil.example", "https:///nohost", "https://ex ample.com", "https://\u0430pple.com",
            "steam://run/1"}) {
            assertNull(ShaderPackInfo.address(bad), bad);
        }
        ShaderPackInfo info = parse("{\"links\": {\"discord\": \"http://discord.gg/x\"}}");
        assertTrue(info.links().isEmpty());
        assertEquals(1, info.warnings().size());
    }

    @Test
    void wrongTypesAreLeftOutWithAWarning() {
        ShaderPackInfo info = parse("{\"authors\": \"Ana\", \"links\": [], \"credits\": {}, \"author\": \"Ana\"}");
        assertEquals("Ana", info.authorNames());
        assertNull(info.credits());
        assertEquals(3, info.warnings().size());
    }

    @Test
    void textsAreCleanedAndCut() {
        assertEquals("a b", ShaderPackInfo.clean("a\u202Eb", 10));
        assertEquals("cred", ShaderPackInfo.clean("\u00A7cred", 10).strip());
        assertEquals(10, ShaderPackInfo.clean("x".repeat(50), 10).length());
        assertNull(ShaderPackInfo.clean(" \n", 10));
    }

    @Test
    void whatItIsMadeFor() {
        assertEquals("Radiante 1.2+  ·  radiante/v1",
            parse("{\"requires\": {\"radiante\": \">=1.2\"}, \"api_version\": 1}").madeFor());
        assertEquals("Radiante <2", parse("{\"requires\": {\"radiante\": \"<2\"}}").madeFor());
        assertNull(parse("{\"api_version\": 0}").madeFor());
    }
}
