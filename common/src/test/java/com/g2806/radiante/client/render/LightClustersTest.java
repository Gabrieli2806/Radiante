package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LightClustersTest {

    private static final float LAMP = 0.0625f;

    private final LightClusters clusters = new LightClusters();

    private void lamp(float x, float normalZ, float area, float level) {
        this.clusters.add(x, 1.0f, normalZ, 0.0f, 0.0f, normalZ, area, level, 1.0f, 0.5f, 0.25f);
    }

    private void rim(float area) {
        this.clusters.add(0.1f, 1.0f, 0.9f, 1.0f, 0.0f, 0.0f, area, 1.0f, 1.0f, 1.0f, 1.0f);
    }

    @Test
    void aFullLampLightsLikeATorch() {
        lamp(0.0f, 1.0f, LAMP, 1.0f);
        LightClusters.Light[] lights = this.clusters.finish();
        assertEquals(1, lights.length);
        assertEquals(1.0f, LightClusters.strength(lights[0], 1.0f), 1e-5f);
        assertEquals(1.0f, lights[0].z, 1e-5f);
        assertEquals(1.0f, lights[0].red, 1e-5f);
        assertEquals(0.5f, lights[0].green, 1e-5f);
    }

    @Test
    void aModelDrawnLargerLightsMoreUpToATorch() {
        lamp(0.0f, 1.0f, LAMP / 4.0f, 1.0f);
        LightClusters.Light light = this.clusters.finish()[0];
        assertEquals(0.5f, LightClusters.strength(light, 1.0f), 1e-5f);
        assertEquals(1.0f, LightClusters.strength(light, 2.0f), 1e-5f);
        assertEquals(1.0f, LightClusters.strength(light, 8.0f), 1e-5f);
    }

    @Test
    void headlightsAndTailLightsStayApartInTheModelsOrder() {
        lamp(-0.5f, 1.0f, LAMP, 1.0f);
        lamp(0.5f, 1.0f, LAMP, 1.0f);
        lamp(0.0f, -1.0f, LAMP, 0.4f);
        LightClusters.Light[] lights = this.clusters.finish();
        assertEquals(3, lights.length);
        assertEquals(-0.5f, lights[0].x, 1e-5f);
        assertEquals(0.5f, lights[1].x, 1e-5f);
    }

    @Test
    void aHatOfCrystalsIsAFewLightsAndNoLamp() {
        for (int i = 0; i < 60; i++) {
            lamp(i * 0.01f, i % 2 == 0 ? 1.0f : -1.0f, LAMP, 1.0f);
            lamp(3.0f + i, 1.0f, LAMP, 1.0f);
        }
        LightClusters.Light[] lights = this.clusters.finish();
        assertEquals(LightClusters.MAX_LIGHTS, lights.length);
        float total = 0.0f;
        for (LightClusters.Light light : lights) {
            total += LightClusters.strength(light, 1.0f) * LightClusters.dimming(lights, 1.0f);
        }
        assertTrue(total <= 1.5f + 1e-4f, "all of it no more than a torch and a half");
    }

    @Test
    void whatBarelyGlowsCastsNothing() {
        lamp(0.0f, 1.0f, LAMP, 0.05f);
        assertEquals(0.0f, LightClusters.strength(this.clusters.finish()[0], 1.0f));
    }

    @Test
    void aFlatBrightLampThrowsABeamAndACubeDoesNot() {
        lamp(0.0f, 1.0f, LAMP, 1.0f);
        rim(LAMP * 0.3f);
        LightClusters.Light lamp = this.clusters.finish()[0];
        assertTrue(lamp.beam, "a lamp with a thin rim");
        assertEquals(1.0f, lamp.normalZ, 1e-5f);

        lamp(0.0f, 1.0f, LAMP, 1.0f);
        rim(LAMP);
        for (LightClusters.Light side : this.clusters.finish()) {
            assertFalse(side.beam, "a cube shines all round");
        }

        lamp(0.0f, 1.0f, LAMP, 0.8f);
        assertFalse(this.clusters.finish()[0].beam, "level 12 only glows");
    }

    /** The six faces of a cube of light of this half size. */
    private void cube(float x, float y, float z, float half) {
        float area = 4.0f * half * half;
        for (int side = -1; side <= 1; side += 2) {
            this.clusters.add(x + side * half, y, z, side, 0.0f, 0.0f, area, 1.0f, 1.0f, 1.0f, 1.0f);
            this.clusters.add(x, y + side * half, z, 0.0f, side, 0.0f, area, 1.0f, 1.0f, 1.0f, 1.0f);
            this.clusters.add(x, y, z + side * half, 0.0f, 0.0f, side, area, 1.0f, 1.0f, 1.0f, 1.0f);
        }
    }

    @Test
    void exhaustsDoNotTakeThePlaceOfHeadlights() {
        cube(-0.5f, 0.0f, -2.0f, 0.1f);
        cube(0.5f, 0.0f, -2.0f, 0.1f);
        lamp(-0.5f, 1.0f, 0.005f, 1.0f);
        lamp(0.5f, 1.0f, 0.005f, 1.0f);
        LightClusters.Light[] lights = this.clusters.finish();
        assertEquals(4, lights.length);
        assertTrue(lights[0].beam && lights[1].beam, "the headlights first");
        assertTrue(lights[2].round && lights[3].round, "each exhaust one light all round");
        assertEquals(-2.0f, lights[2].z, 1e-5f);
        assertTrue(LightClusters.radius(lights[2], 1.0f) > 0.17f, "out to the cube's corners");
    }

    @Test
    void theBackOfALampSetInABodyIsNotSeen() {
        // A body from z 0 to 1, its front looking to z 1 and its back to z 0, and a flat element at z 3.
        float[] faces = {
            -1, -1, 1, 2, 0, 0, 0, 2, 0, 0, 0, 1,
            -1, -1, 0, 2, 0, 0, 0, 2, 0, 0, 0, -1,
            -1, -1, 3, 2, 0, 0, 0, 2, 0, 0, 0, 1,
            -1, -1, 3, 2, 0, 0, 0, 2, 0, 0, 0, -1};
        assertTrue(LightClusters.looksInside(faces, 0.0f, 0.0f, 0.9f, 0.0f, 0.0f, -1.0f), "into the body");
        assertFalse(LightClusters.looksInside(faces, 0.0f, 0.0f, 1.1f, 0.0f, 0.0f, 1.0f), "at a flat element's front");
        assertFalse(LightClusters.looksInside(faces, 0.0f, 0.0f, -0.1f, 0.0f, 0.0f, -1.0f), "into the open");
        assertFalse(LightClusters.looksInside(faces, 5.0f, 0.0f, 0.9f, 0.0f, 0.0f, -1.0f), "beside it");
    }

    @Test
    void aDimOrnamentLeavesTheLampsBesideItTheirBeams() {
        lamp(-0.3f, 1.0f, LAMP * 0.2f, 1.0f);
        lamp(0.0f, 1.0f, LAMP * 2.0f, 0.6f);
        this.clusters.add(0.1f, 1.0f, 0.9f, 1.0f, 0.0f, 0.0f, LAMP * 0.3f, 0.3f, 1.0f, 1.0f, 1.0f);
        lamp(0.3f, 1.0f, LAMP * 0.2f, 1.0f);
        LightClusters.Light light = this.clusters.finish()[0];
        assertTrue(light.beam);
        assertEquals(1.0f, light.weight / light.area, 1e-5f, "at their own level");
    }

    @Test
    void eachModelStartsAnew() {
        lamp(0.0f, 1.0f, LAMP, 1.0f);
        this.clusters.finish();
        assertEquals(0, this.clusters.finish().length);
    }
}
