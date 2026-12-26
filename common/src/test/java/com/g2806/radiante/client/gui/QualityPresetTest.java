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
    }

    @Test
    void aComputersLevelsStayAsTheyWere() {
        for (QualityPreset level : QualityPreset.values()) {
            assertEquals(level.renderDistance, level.chunks(false));
            assertEquals(level.volumetricFog, level.fog(false));
            assertEquals(level.cloudMode, level.clouds(false));
            assertEquals(level.dlssMode, level.upscalerStep(false));
        }
    }
}
