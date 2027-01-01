package com.g2806.radiante.client.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Packs made for Radiante PT, the ray tracer before Radiante Flux: what of them is still drawn. */
class PackForFluxTest {

    /** They are read by nothing now, and the shader pack screen says so. */
    @Test
    void theFilesOfTheOldTracerAreToldApart() {
        for (String file : List.of("pt/pt_bounce.glsl", "world/main/main_guides.glsl", "world/world.rgen")) {
            assertTrue(ShaderPackLibrary.pathTracerFile(file), file);
        }
        for (String file : List.of("hooks/ray_origins.glsl", "common/block_light.glsl", "world/flux/finish.comp",
            "mine/pt/noise.glsl", "pt/")) {
            assertFalse(ShaderPackLibrary.pathTracerFile(file), file);
        }
    }

    @Test
    void aPackWithATracerOfItsOwnNeedsTheOldOne() {
        assertTrue(ShaderPackLibrary.needsPathTracer(json("{\"passes\": [{\"name\": \"world\", \"type\": \"ray_tracing\"}]}")));
        assertFalse(ShaderPackLibrary.needsPathTracer(json("{\"passes\": [{\"name\": \"world\", \"type\": \"compute\"}]}")));
        assertFalse(ShaderPackLibrary.needsPathTracer(json(
            "{\"passes\": [{\"name\": \"world\", \"type\": \"ray_tracing\"}], \"ray_query\": {}}")));
        assertEquals(ShaderPackManifest.MADE_FOR_PATH_TRACER, ShaderPackManifest.check(json(
            "{\"extends\": \"radiante-pt@1\", \"requires\": {\"features\": [\"denoiser_signals\"]}}"), "1.6.0").key());
    }

    @Test
    void aPackMaySayItIsWrittenForFlux() {
        assertTrue(ShaderPackManifest.writtenForFlux(JsonParser.parseString(
            "{\"requires\": {\"features\": [\"noise\", \"flux?\"]}}").getAsJsonObject()));
        assertFalse(ShaderPackManifest.writtenForFlux(JsonParser.parseString("{}").getAsJsonObject()));
        assertFalse(ShaderPackManifest.writtenForFlux(null));
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }
}
