package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A sky a resource pack draws: its file, the signal in the fog, the light over time and the shader put together. */
class PackSkyTest {

    private static PackSky.Definition sky(String json) {
        return PackSky.Definition.parse(JsonParser.parseString(json).getAsJsonObject());
    }

    /** The one in the documentation (docs/dev/pack-sky.md). */
    private static PackSky.Definition example() throws IOException {
        return sky(Files.readString(Path.of("../docs/dev/pack-sky-example.json")));
    }

    @Test
    void theFogSaysWhichSkyOnlyWhenItIsASignal() throws IOException {
        PackSky.Signal signal = example().signal();
        assertEquals(1.5f, signal.read(1.5f, 256.0f));
        assertTrue(Float.isNaN(signal.read(1.5f, 1.5f)), "water and blindness write both alike");
        assertTrue(Float.isNaN(signal.read(256.0f, 1.5f)));
        assertTrue(Float.isNaN(signal.read(Float.NaN, 256.0f)));
    }

    @Test
    void aSkyboxStandsInWhereTheFogSaysNothing() {
        String rest = "\"shader\":\"a:b.glsl\",\"function\":\"f\"}";
        PackSky.Definition both = sky("{\"format\":1,\"signal\":{\"fog\":\"sky_end\",\"min\":1,\"max\":4},\"skybox\":{\"end\":0}," + rest);
        assertEquals(1.5f, both.now(1.5f, 256.0f, "end", false), "the fog's signal goes first");
        assertEquals(0.0f, both.now(256.0f, 256.0f, "end", false));
        assertTrue(Float.isNaN(both.now(256.0f, 256.0f, "end", true)), "no sky is drawn in lava or while blind");
        assertTrue(Float.isNaN(both.now(256.0f, 128.0f, "overworld", false)));
        PackSky.Definition alone = sky("{\"format\":1,\"skybox\":{\"end\":2}," + rest);
        assertEquals(2.0f, alone.now(1.5f, 256.0f, "end", false));
        assertThrows(IllegalArgumentException.class, () -> sky("{\"format\":1," + rest), "one of the two is needed");
        assertThrows(IllegalArgumentException.class, () -> sky("{\"format\":1,\"skybox\":{\"moon\":2}," + rest));
    }

    @Test
    void aFileWithoutAFunctionIsAboutThePictureOfTheSky() {
        PackSky.Definition light = sky("{\"format\":1,\"lights\":[{\"from\":0,\"to\":0,\"keys\":[{\"direction\":[0,1,1]}]}]}");
        assertEquals(null, light.function());
        assertTrue(light.automatic() && light.smooth() && light.pixels() == 0);
        assertEquals(0, light.lightAt(0.0f));
        assertFalse(sky("{\"format\":1,\"automatic\":false}").automatic(), "a pack that wants none of it says so");
        assertThrows(IllegalArgumentException.class,
            () -> sky("{\"format\":1,\"skybox\":{\"end\":0},\"shader\":\"a:b.glsl\"}"), "a shader is no use without its function");
        String shader = PackSky.wrap(null, null);
        assertTrue(shader.contains("vec3 color = radianteSky.fog.rgb;") && shader.contains("radiantePicture"));
    }

    @Test
    void theLightGoesFromKeyToKey() throws IOException {
        PackSky.Definition sky = example();
        assertEquals(0, sky.lightAt(1.0f));
        assertEquals(0, sky.lightAt(1.95f), "past the end, where lightning goes, it is still that sky");
        assertEquals(1, sky.lightAt(2.0f));
        assertEquals(-1, sky.lightAt(0.5f));
        PackSky.Light light = sky.lights().getFirst();
        assertEquals(0.75f, light.at(1.0f).share(), 1.0e-6f);
        assertEquals(0.675f, light.at(1.27f).share(), 1.0e-4f);
        assertEquals(0.4f, light.at(5.0f).share(), 1.0e-6f);
        assertEquals(1.0f, light.at(1.27f).direction().length(), 1.0e-5f);
    }

    @Test
    void anIncludeGoesInOnceAndWithoutItsVersion() throws IOException {
        Map<String, String> files = Map.of("my_pack:skies.glsl", "#version 330\n#include <common.glsl>\n#moj_import <minecraft:common.glsl>\nB",
            "minecraft:common.glsl", "#extension GL_ARB_x : require\nA");
        StringBuilder out = new StringBuilder();
        PackSky.include(files::get, "my_pack:skies.glsl", out, new HashSet<>());
        assertEquals("A\nB\n", out.toString());
        String shader = PackSky.wrap(example().function(), out.toString());
        assertTrue(shader.startsWith("#version 460\n"));
        assertTrue(shader.contains("A\nB\n") && shader.contains("my_sky(radianteSky.signal, way,"));
        assertFalse(shader.contains("%"+"%"));
    }

    @Test
    void aWrongDefinitionIsRefused() {
        String signal = "\"signal\":{\"fog\":\"sky_end\",\"min\":1,\"max\":2},\"shader\":\"a:b.glsl\"";
        assertThrows(IllegalArgumentException.class, () -> sky("{\"format\":2}"));
        assertThrows(IllegalArgumentException.class, () -> sky("{\"format\":1," + signal + ",\"function\":\"f(); void g\"}"));
        assertThrows(IllegalArgumentException.class, () -> sky("{\"format\":1," + signal + ",\"function\":\"f\",\"pixels\":9000}"));
        assertThrows(IllegalArgumentException.class,
            () -> sky("{\"format\":1," + signal + ",\"function\":\"f\",\"lights\":[{\"from\":1,\"to\":2,\"keys\":[]}]}"));
    }
}
