package com.g2806.radiante.client.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Stored settings still at the old default Light Style go to the new one; a look the player made stays. */
class StoredLightStyleTest {

    private static final String[] NAMES =
        {"exposure_bias", "local_tone_mapping", "curve_shift", "contrast", "shadow_contrast"};

    private static List<Pipeline.StoredAttribute> stored(String... values) {
        List<Pipeline.StoredAttribute> attributes = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            Pipeline.StoredAttribute attribute = new Pipeline.StoredAttribute();
            attribute.name = "render_pipeline.module.tone_mapping.attribute." + NAMES[i];
            attribute.value = values[i];
            attributes.add(attribute);
        }
        return attributes;
    }

    private static List<String> values(List<Pipeline.StoredAttribute> attributes) {
        return attributes.stream().map(attribute -> attribute.value).toList();
    }

    @Test
    void cinematicGoesToBalanced() {
        List<Pipeline.StoredAttribute> attributes = stored("-0.5", "0.150", "-0.15", "1.06", "0.12");
        assertTrue(PipelineStore.cinematicToBalanced(Pipeline.TONE_MAPPING_MODULE_NAME, attributes));
        assertEquals(List.of("0.0", "0.4", "0.05", "1.0", "0.0"), values(attributes));
    }

    @Test
    void aLookChangedByHandStays() {
        List<Pipeline.StoredAttribute> attributes = stored("-0.5", "0.15", "-0.15", "1.06", "0.2");
        assertFalse(PipelineStore.cinematicToBalanced(Pipeline.TONE_MAPPING_MODULE_NAME, attributes));
        assertEquals(List.of("-0.5", "0.15", "-0.15", "1.06", "0.2"), values(attributes));
    }

    @Test
    void anotherModuleOrAMissingValueIsLeftAlone() {
        assertFalse(PipelineStore.cinematicToBalanced("render_pipeline.module.dlss.name",
            stored("-0.5", "0.15", "-0.15", "1.06", "0.12")));
        assertFalse(PipelineStore.cinematicToBalanced(Pipeline.TONE_MAPPING_MODULE_NAME, stored("-0.5", "0.15")));
        assertFalse(PipelineStore.cinematicToBalanced(Pipeline.TONE_MAPPING_MODULE_NAME, null));
    }
}
