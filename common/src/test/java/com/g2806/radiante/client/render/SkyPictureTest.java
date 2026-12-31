package com.g2806.radiante.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.Function;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** What is read out of a small picture of the sky: whether two are the same, and where the light in one comes from. */
class SkyPictureTest {

    private static final int N = SkyPicture.SIZE;

    private static int[] picture(Function<Vector3f, Float> grey) {
        int[] picture = new int[SkyPicture.TEXELS];
        Vector3f way = new Vector3f();
        for (int i = 0; i < picture.length; i++) {
            SkyPicture.direction(i / (N * N), (i % N + 0.5f) / N * 2.0f - 1.0f, (i / N % N + 0.5f) / N * 2.0f - 1.0f, way);
            int value = Math.clamp(Math.round(grey.apply(way) * 255.0f), 0, 255);
            picture[i] = 0xFF000000 | value << 16 | value << 8 | value;
        }
        return picture;
    }

    private static float degrees(Vector3f a, org.joml.Vector3fc b) {
        return (float) Math.toDegrees(Math.acos(Math.clamp(a.dot(b), -1.0f, 1.0f)));
    }

    /** A dark sky with a round body of a size in degrees. */
    private static int[] withBody(Vector3f at, float size) {
        return picture(way -> degrees(at, way) < size ? 1.0f : 0.2f);
    }

    @Test
    void thePictureIsReadAsTheCameraDrewIt() {
        // One texel of face 4 (+z) as the camera has it: right of the middle is -x there, and rows go up.
        ByteBuffer data = ByteBuffer.allocate(3 * N * 2 * N * 4).order(ByteOrder.LITTLE_ENDIAN);
        int right = N - 3;
        int up = N - 5;
        data.putInt(((N + up) * 3 * N + N + right) * 4, 0x00123456);
        int[] picture = SkyPicture.read(data, 3 * N, 0);
        int found = -1;
        for (int i = 0; i < picture.length; i++) {
            found = picture[i] == 0x00123456 ? i : found;
        }
        assertEquals(4, found / (N * N));
        Vector3f way = new Vector3f();
        SkyPicture.direction(4, (found % N + 0.5f) / N * 2.0f - 1.0f, (found / N % N + 0.5f) / N * 2.0f - 1.0f, way);
        assertTrue(way.z > 0.0f && way.x < 0.0f && way.y > 0.0f);
    }

    @Test
    void roundingIsNoDifferenceAndAFewStarsAre() {
        int[] sky = picture(way -> 0.3f + 0.2f * way.y);
        int[] rounded = sky.clone();
        for (int i = 0; i < rounded.length; i += 2) {
            rounded[i] += 0x00020202;
        }
        assertEquals(0.0f, SkyPicture.difference(sky, rounded));
        int[] stars = sky.clone();
        for (int i = 0; i < stars.length; i += 50) {
            stars[i] = 0xFFFFFFFF;
        }
        assertEquals(0.02f, SkyPicture.difference(sky, stars), 0.001f);
        assertTrue(SkyPicture.change(sky, picture(way -> 0.9f)) > 0.05f);
        assertTrue(SkyPicture.change(sky, stars) < 0.05f);
    }

    @Test
    void aBodyInTheSkyIsWhereTheLightComesFrom() {
        for (Vector3f at : new Vector3f[] {new Vector3f(0.4f, 0.5f, 0.75f).normalize(), new Vector3f(-0.9f, 0.3f, 0.1f).normalize(),
            new Vector3f(0.1f, 0.95f, -0.1f).normalize()}) {
            SkyPicture.Light light = SkyPicture.light(withBody(at, 6.0f));
            assertTrue(light.share() > 0.2f, "share " + light.share());
            assertTrue(degrees(at, light.direction()) < 2.0f, "off by " + degrees(at, light.direction()));
        }
    }

    @Test
    void aRingRoundADarkDiscIsLitFromItsMiddle() {
        Vector3f at = new Vector3f(0.0f, 0.53f, 0.85f).normalize();
        SkyPicture.Light light = SkyPicture.light(picture(way -> {
            float off = degrees(at, way);
            return off > 7.0f && off < 9.5f ? 1.0f : 0.1f;
        }));
        assertTrue(light.share() > 0.2f, "share " + light.share());
        assertTrue(degrees(at, light.direction()) < 3.0f, "off by " + degrees(at, light.direction()));
    }

    @Test
    void anEvenSkyLightsFromAllOver() {
        assertEquals(0.0f, SkyPicture.light(picture(way -> 0.6f)).share());
        assertEquals(0.0f, SkyPicture.light(picture(way -> 0.35f + 0.25f * Math.max(way.y, 0.0f))).share());
        assertEquals(0.0f, SkyPicture.light(picture(way -> 0.0f)).share());
        // What is brightest under the horizon is not a light.
        assertEquals(0.0f, SkyPicture.light(withBody(new Vector3f(0.0f, -1.0f, 0.0f), 20.0f)).share());
    }

    @Test
    void cloudsAndASecondLikeItAreNoSun() {
        Vector3f at = new Vector3f(0.4f, 0.5f, 0.75f).normalize();
        // A white bar across a blue sky, as wide as a sun and much longer.
        assertEquals(0.0f, SkyPicture.light(picture(way -> Math.abs(way.y - 0.4f) < 0.06f && way.z > 0.3f ? 0.95f : 0.5f)).share());
        Vector3f other = new Vector3f(-0.7f, 0.4f, -0.3f).normalize();
        assertEquals(0.0f, SkyPicture.light(picture(way -> degrees(at, way) < 4.0f || degrees(other, way) < 4.0f ? 0.9f : 0.2f)).share());
        // With a glow round it, by day.
        SkyPicture.Light sun = SkyPicture.light(picture(way -> degrees(at, way) < 3.5f ? 1.0f
            : 0.55f + 0.25f * (float) Math.exp(-degrees(at, way) / 8.0f)));
        assertTrue(sun.share() > 0.2f && degrees(at, sun.direction()) < 2.0f);
    }

    @Test
    void theGamesOwnSunIsTakenByItsPath() {
        Vector3f sun = new Vector3f(0.5f, 0.6f, 0.1f).normalize();
        int[] sky = withBody(new Vector3f(sun).rotateZ(0.03f), 6.0f);
        assertEquals(0.0f, degrees(sun, SkyPicture.light(sky, new Vector3f(sun)).direction()), 0.05f);
        Vector3f elsewhere = new Vector3f(-0.5f, 0.6f, 0.1f).normalize();
        assertTrue(degrees(elsewhere, SkyPicture.light(sky, elsewhere).direction()) > 30.0f, "it is hidden behind the pack's sky");
    }

    @Test
    void aLightIsFollowedSlowlyAndNotAtEveryBlink() {
        Vector3f first = new Vector3f(0.0f, 0.6f, 0.8f);
        Vector3f second = new Vector3f(0.8f, 0.6f, 0.0f);
        SkyPicture.Follower follower = new SkyPicture.Follower();
        follower.restart(new SkyPicture.Light(first, 0.5f));
        assertEquals(0.0f, follower.step(0.016f).share(), "nothing is believed at first sight");
        run(follower, first, 4.0f);
        assertEquals(0.5f, follower.step(0.016f).share(), 1.0e-3f);
        run(follower, second, 1.0f);
        assertEquals(0.0f, degrees(first, run(follower, first, 1.0f).direction()), 0.05f, "a rocket went off elsewhere");
        Vector3f before = first;
        boolean dark = false;
        for (int i = 0; i < 400; i++) {
            follower.look(new SkyPicture.Light(second, 0.5f));
            SkyPicture.Light light = follower.step(0.016f);
            // It goes over only while it casts nothing.
            dark |= light.share() == 0.0f;
            assertTrue(degrees(before, light.direction()) < 0.9f || light.share() < 0.05f);
            before = new Vector3f(light.direction());
        }
        assertTrue(dark && degrees(second, before) < 1.5f);
        assertEquals(0.5f, follower.step(0.016f).share(), 1.0e-3f);
    }

    private static SkyPicture.Light run(SkyPicture.Follower follower, Vector3f at, float seconds) {
        SkyPicture.Light light = SkyPicture.Light.WHOLE_SKY;
        for (float t = 0.0f; t < seconds; t += 0.016f) {
            follower.look(new SkyPicture.Light(at, 0.5f));
            light = follower.step(0.016f);
        }
        return light;
    }
}
