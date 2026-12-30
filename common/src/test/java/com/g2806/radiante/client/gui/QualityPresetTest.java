package com.g2806.radiante.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class QualityPresetTest {

    @Test
    void onAPhoneLowIsLessThanItStartsWith() {
        assertEquals(6, QualityPreset.MEDIUM.chunks(true));
        assertTrue(QualityPreset.LOW.chunks(true) < QualityPreset.MEDIUM.chunks(true));
        assertTrue(!QualityPreset.LOW.fog(true) && QualityPreset.MEDIUM.fog(true));
        assertEquals(0, QualityPreset.MEDIUM.upscalerStep(true));
        assertEquals(4, QualityPreset.LOW.fluxCacheUpdates(true));
    }

    @Test
    void aPhonesLevelsOfFluxAreItsLightest() {
        for (QualityPreset level : QualityPreset.values()) {
            if (level == QualityPreset.CUSTOM) {
                continue;
            }
            assertEquals(false, level.fluxFullLight(true));
            assertEquals(false, level.fluxSharpReflections(true));
            assertEquals(1, level.fluxGatherRays(true));
            assertTrue(level.fluxCacheUpdates(true) <= 8);
        }
    }

    @Test
    void noLevelChoosesARealisticLook() {
        for (QualityPreset level : QualityPreset.values()) {
            // Off or Vanilla: volumetric clouds are an extra, not a step of quality.
            assertTrue(level.clouds(false) <= 1 && level.clouds(true) <= 1, level.name());
        }
        assertEquals(1, QualityPreset.ULTRA.clouds(false));
    }

    @Test
    void aComputersLevelsStayAsTheyWere() {
        for (QualityPreset level : QualityPreset.values()) {
            assertEquals(level.renderDistance, level.chunks(false));
            assertEquals(level.volumetricFog, level.fog(false));
            assertEquals(level.cloudMode, level.clouds(false));
            assertEquals(level.dlssMode, level.upscalerStep(false));
            assertEquals(level.parallax, level.parallax(false));
            assertEquals(level.fluxFullLight, level.fluxFullLight(false));
            assertEquals(level.fluxCacheUpdates, level.fluxCacheUpdates(false));
        }
    }
}
