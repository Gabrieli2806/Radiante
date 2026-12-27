package com.g2806.radiante.client.pipeline;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which packs Radiante Flux can draw, and which debug views it has. */
class PackForFluxTest {

    private static void put(Path pack, String file) throws IOException {
        Files.createDirectories(pack.resolve(file).getParent());
        Files.writeString(pack.resolve(file), "");
    }

    @Test
    void aPackThatReplacesFilesOfThePathTracerIsNotForFlux(@TempDir Path folder) throws IOException {
        put(folder, "hooks/ray_origins.glsl");
        put(folder, "common/block_light.glsl");
        put(folder, "world/phone/finish.comp");
        put(folder, "mine/pt/noise.glsl");
        assertFalse(ShaderPackLibrary.replacesPathTracer(folder));
        put(folder, "pt/pt_bounce.glsl");
        assertTrue(ShaderPackLibrary.replacesPathTracer(folder));
        assertTrue(ShaderPackLibrary.pathTracerFile("world/main/main_guides.glsl"));
        assertFalse(ShaderPackLibrary.pathTracerFile("pt/"));
    }

    @Test
    void aPackMaySayItIsWrittenForBoth() {
        assertTrue(ShaderPackManifest.writtenForFlux(JsonParser.parseString(
            "{\"requires\": {\"features\": [\"noise\", \"flux?\"]}}").getAsJsonObject()));
        assertFalse(ShaderPackManifest.writtenForFlux(JsonParser.parseString("{}").getAsJsonObject()));
        assertFalse(ShaderPackManifest.writtenForFlux(null));
    }

    /** A view that is renamed or taken away in configs.json must not stay in the list of those Flux lacks. */
    @Test
    void theViewsFluxLacksAreViewsOfThePack() throws IOException {
        Path config = Path.of("../native/src/shader/world/ray_tracing/internal/radiante-pt/configs.json");
        JsonArray views = JsonParser.parseString(Files.readString(config)).getAsJsonObject().getAsJsonArray("debug_views");
        Set<String> names = new HashSet<>();
        for (JsonElement view : views) {
            names.add(view.getAsJsonObject().get("name").getAsString());
        }
        Set<String> gone = new HashSet<>(FluxSettings.NO_DEBUG_VIEWS);
        gone.removeAll(names);
        assertEquals(Set.of(), gone);
    }
}
