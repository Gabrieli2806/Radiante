package com.g2806.radiante.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TouchMenuTest {

    private static TouchMenu.Press pressed() {
        TouchMenu.Press press = new TouchMenu.Press();
        press.begin(100, 100, 40, 1000);
        return press;
    }

    @Test
    void aPressThatTremblesIsStillAPress() {
        TouchMenu.Press press = pressed();
        assertFalse(press.scrolls(103));
        assertTrue(press.end());
        // Let go twice, it acts once.
        assertFalse(press.end());
    }

    @Test
    void aDragScrollsWithTheFingerAndPressesNothing() {
        TouchMenu.Press press = pressed();
        assertTrue(press.scrolls(70));
        assertEquals(70.0, press.scrollAt(70));
        // Back where it began it is still a drag.
        assertTrue(press.scrolls(100));
        assertEquals(40.0, press.scrollAt(100));
        assertFalse(press.end());
    }

    @Test
    void aSliderIsMovedSidewaysOnly() {
        assertTrue(pressed().sideways(110, 104));
        assertFalse(pressed().sideways(110, 120));
        assertFalse(pressed().sideways(102, 100));
        TouchMenu.Press scrolling = pressed();
        scrolling.scrolls(80);
        assertFalse(scrolling.sideways(180, 80));
    }

    @Test
    void heldItIsReadNotPressed() {
        TouchMenu.Press press = pressed();
        assertFalse(press.held(1000 + TouchMenu.HOLD_MS - 1));
        assertTrue(press.held(1000 + TouchMenu.HOLD_MS));
        press.scrolls(50);
        assertFalse(press.held(5000));
    }
}
