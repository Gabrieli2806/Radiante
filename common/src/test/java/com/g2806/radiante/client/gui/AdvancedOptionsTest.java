package com.g2806.radiante.client.gui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.g2806.radiante.client.pipeline.PipelineSettings;
import com.g2806.radiante.client.pipeline.RtAttributes;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What has a row of its own must not come again under Advanced, where the two could be set to different values. */
class AdvancedOptionsTest {

    @Test
    void aSettingWithARowOfItsOwnIsNotUnderAdvancedToo() {
        for (String attribute : List.of(PipelineSettings.DLSS_MODE_ATTRIBUTE, PipelineSettings.FSR_MODE_ATTRIBUTE,
            PipelineSettings.XESS_MODE_ATTRIBUTE, PipelineSettings.CLOUD_MODE_ATTRIBUTE,
            PipelineSettings.VOLUMETRIC_LIGHT_ATTRIBUTE, RtAttributes.PARALLAX_ATTRIBUTE,
            Tunable.FSR_SHARPNESS.attribute)) {
            assertTrue(AdvancedOptions.covered().contains(attribute), attribute);
        }
    }
}
