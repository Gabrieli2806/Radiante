package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class AutomaticResolutionTest {

    @Test
    void theSizeStaysWholeWhereAPictureIsWantedWhole() {
        assertEquals(60, AutomaticResolution.wanted(60, false, false, false));
        assertEquals(0, AutomaticResolution.wanted(0, false, false, false));
        assertEquals(0, AutomaticResolution.wanted(60, true, false, false));
        assertEquals(0, AutomaticResolution.wanted(60, false, true, false));
        assertEquals(0, AutomaticResolution.wanted(60, false, false, true));
    }
}
