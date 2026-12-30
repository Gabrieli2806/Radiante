package com.g2806.radiante.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GpuLineTest {

    @Test
    void namesTheTracerOnceAndThePassesByWhatTheyDo() {
        assertEquals("Radiante GPU: 2.54 ms · Flux (prepare 0.27, camera 0.18, light_grid_resolve 0.06, DLSS 1.10)",
            RadianteDebugEntries.gpuLine(
                "2.54 ms (prepare 0.27, flux_camera 0.18, light_grid_resolve 0.06, DLSS 1.10)", true));
        assertEquals("Radiante GPU: 8.29 ms · PT (world 5.20)",
            RadianteDebugEntries.gpuLine("8.29 ms (world 5.20)", false));
        assertEquals("Radiante GPU: 0.40 ms · Flux", RadianteDebugEntries.gpuLine("0.40 ms", true));
        assertEquals("Radiante GPU: 2.00 ms · Flux (camera 0.18)",
            RadianteDebugEntries.gpuLine("2.00 ms (flux_camera 0.18)", true));
    }
}
