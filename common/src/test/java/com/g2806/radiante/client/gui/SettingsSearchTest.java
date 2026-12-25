package com.g2806.radiante.client.gui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SettingsSearchTest {

    private static boolean finds(String search, String text) {
        return SettingsSearch.matches(SettingsSearch.fold(search), text);
    }

    @Test
    void capitalsAndAccentsDoNotCount() {
        assertTrue(finds("reconstruccion", "Reconstrucción de Rayos"));
        assertTrue(finds("RECONSTRUCCIÓN", "Reconstruccion"));
        assertTrue(finds("体积", "体积雾"));
    }

    @Test
    void everyWordIsLookedForInAnyOrder() {
        assertTrue(finds("light brightness", "Brightness of a Light"));
        assertTrue(finds("fog  vol", "Volumetric Fog"));
        assertFalse(finds("fog clouds", "Volumetric Fog"));
    }
}
