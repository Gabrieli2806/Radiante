package com.g2806.radiante.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class QualityPresetTest {

    @Test
    void onAPhoneLowIsLessThanItStartsWith() {
        assertEquals(6, QualityPreset.MEDIUM.chunks(true));
        assertTrue(QualityPreset.LOW.chunks(true) < QualityPreset.MEDIUM.chunks(true));
        assertEquals(0, QualityPreset.MEDIUM.upscalerStep(true));
    }

    /** What a level sets for the look has one value for every system; only distance and pixels may ask for a phone. */
    @Test
    void onlyDistanceAndPixelsKnowAPhone() {
        List<String> asked = Arrays.stream(QualityPreset.class.getDeclaredMethods())
            .filter(method -> Arrays.equals(method.getParameterTypes(), new Class<?>[] {boolean.class}))
            .map(Method::getName).sorted().toList();
        assertEquals(List.of("chunks", "upscalerStep"), asked);
    }

    @Test
    void noLevelChoosesARealisticLook() {
        for (QualityPreset level : QualityPreset.values()) {
            // Off or Vanilla: volumetric clouds are an extra, not a step of quality.
            assertTrue(level.cloudMode <= 1, level.name());
        }
        assertEquals(1, QualityPreset.ULTRA.cloudMode);
    }

    @Test
    void aComputersLevelsStayAsTheyWere() {
        for (QualityPreset level : QualityPreset.values()) {
            assertEquals(level.renderDistance, level.chunks(false));
            assertEquals(level.dlssMode, level.upscalerStep(false));
        }
    }
}
