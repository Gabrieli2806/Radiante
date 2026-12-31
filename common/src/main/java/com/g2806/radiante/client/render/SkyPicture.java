package com.g2806.radiante.client.render;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * What can be read out of a small picture of the whole sky: whether two of them show the same sky, and where most of the
 * light in one comes from. Nothing of Minecraft in here (SkyPictureTest); SkyCapture takes the pictures.
 *
 * <p>A picture is the six faces of a cube, three by two in one image, each {@link #SIZE} texels a side, as
 * PackSky.wrap's radianteDirection has them.
 */
final class SkyPicture {

    static final int SIZE = 64;
    static final int TEXELS = 6 * SIZE * SIZE;

    /** Further apart than this in one channel, of 255, two texels are not the same: rounding never gets there. */
    private static final int SAME = 5;

    // The light is looked for in a picture half as wide: a texel is under three degrees there, about the size of the sun.
    private static final int HALF = SIZE / 2;
    private static final int COARSE = 6 * HALF * HALF;
    /** The half widths, in degrees, of the discs looked for: a sun or a moon, a large one, and an eclipse with its ring. */
    private static final float[] DISCS = {3.4f, 6.0f, 10.0f};
    /** A spot is only looked at when nothing this near to it is brighter, and only so many of them for each size. */
    private static final float ALONE = 8.0f;
    private static final int SPOTS = 12;
    private static final int SECTORS = 8;
    /** How uneven the sky round a disc may be. Round a sun it is as bright on every side; round a bright cloud it is not. */
    private static final float UNEVEN = 2.0f;
    /** How far a disc has to stand out from round it, of its own brightness, how bright it has to be, and how alone. */
    private static final float STANDS_OUT = 0.15f;
    private static final float BRIGHT = 0.3f;
    private static final float SECOND = 0.35f;
    private static final float ELSEWHERE = (float) Math.cos(Math.toRadians(20.0));
    /** Lower than this a light only grazes the ground, and its shadows would cover everything. */
    private static final float LOWEST = 0.12f;
    private static final float LEAST_SHARE = 0.35f;
    private static final float MOST_SHARE = 0.65f;

    private static final float[] WAYS = new float[COARSE * 3];
    private static final float[] SOLID_ANGLE = new float[COARSE];
    /** Over the horizon, for each size of disc the texels in one round each texel, and the ones a brighter spot may not be in. */
    private static final int[][][] IN_DISC = new int[DISCS.length][COARSE][];
    private static final int[][] NEAR_BY = new int[COARSE][];

    static {
        Vector3f way = new Vector3f();
        for (int i = 0; i < COARSE; i++) {
            float x = (i % HALF + 0.5f) / HALF * 2.0f - 1.0f;
            float y = (i / HALF % HALF + 0.5f) / HALF * 2.0f - 1.0f;
            direction(i / (HALF * HALF), x, y, way);
            WAYS[3 * i] = way.x;
            WAYS[3 * i + 1] = way.y;
            WAYS[3 * i + 2] = way.z;
            SOLID_ANGLE[i] = (float) Math.pow(1.0 + x * x + y * y, -1.5);
        }
        for (int i = 0; i < COARSE; i++) {
            if (WAYS[3 * i + 1] > 0.0f) {
                for (int disc = 0; disc < DISCS.length; disc++) {
                    IN_DISC[disc][i] = within(i, DISCS[disc]);
                }
                NEAR_BY[i] = within(i, ALONE);
            }
        }
    }

    private static int[] within(int middle, float degrees) {
        float least = (float) Math.cos(Math.toRadians(degrees));
        return java.util.stream.IntStream.range(0, COARSE).filter(i -> WAYS[3 * i + 1] > 0.0f
            && cosine(i, WAYS[3 * middle], WAYS[3 * middle + 1], WAYS[3 * middle + 2]) > least).toArray();
    }

    private static float cosine(int texel, float x, float y, float z) {
        return WAYS[3 * texel] * x + WAYS[3 * texel + 1] * y + WAYS[3 * texel + 2] * z;
    }

    /** Where the light of a sky comes from and how much of it does; {@code share} 0: from the whole of it. */
    record Light(Vector3fc direction, float share) {
        static final Light WHOLE_SKY = new Light(new Vector3f(0.0f, 1.0f, 0.0f), 0.0f);
    }

    private SkyPicture() {
    }

    /** The way through a point of a face, -1 to 1 from its left and from its top. */
    static void direction(int face, float x, float y, Vector3f out) {
        switch (face) {
            case 0 -> out.set(1.0f, -y, -x);
            case 1 -> out.set(-1.0f, -y, x);
            case 2 -> out.set(x, 1.0f, y);
            case 3 -> out.set(x, -1.0f, -y);
            case 4 -> out.set(x, -y, 1.0f);
            default -> out.set(-x, -y, -1.0f);
        }
        out.normalize();
    }

    /**
     * A picture out of what the GPU handed back, whose rows are {@code rowTexels} wide and whose faces begin at row
     * {@code firstRow}. The faces are drawn as a camera sees them and from the bottom up, which is this picture's turned
     * half way round.
     */
    static int[] read(ByteBuffer data, int rowTexels, int firstRow) {
        int[] picture = new int[TEXELS];
        for (int face = 0; face < 6; face++) {
            for (int y = 0; y < SIZE; y++) {
                int row = firstRow + face / 3 * SIZE + SIZE - 1 - y;
                for (int x = 0; x < SIZE; x++) {
                    picture[(face * SIZE + y) * SIZE + x] =
                        data.getInt((row * rowTexels + face % 3 * SIZE + SIZE - 1 - x) * 4);
                }
            }
        }
        return picture;
    }

    /** How much of the sky is not the same in both, 0 to 1. */
    static float difference(int[] a, int[] b) {
        int apart = 0;
        for (int i = 0; i < TEXELS; i++) {
            if (Math.abs((a[i] & 255) - (b[i] & 255)) > SAME || Math.abs((a[i] >> 8 & 255) - (b[i] >> 8 & 255)) > SAME
                || Math.abs((a[i] >> 16 & 255) - (b[i] >> 16 & 255)) > SAME) {
                apart++;
            }
        }
        return (float) apart / TEXELS;
    }

    /** How far apart two pictures are on average, 0 to 1: another sky altogether, or a moment later in the same one. */
    static float change(int[] a, int[] b) {
        long sum = 0;
        for (int i = 0; i < TEXELS; i++) {
            sum += Math.abs((a[i] & 255) - (b[i] & 255)) + Math.abs((a[i] >> 8 & 255) - (b[i] >> 8 & 255))
                + Math.abs((a[i] >> 16 & 255) - (b[i] >> 16 & 255));
        }
        return sum / (TEXELS * 3.0f * 255.0f);
    }

    /** A disc in the sky: how far it stands out from what is round it on every side, of its own brightness, and how bright it is. */
    private record Disc(int middle, int size, float brightness, float standsOut) {
        float weight() {
            return this.standsOut * this.brightness * this.brightness;
        }
    }

    /**
     * Where the light comes from, if there is one bright disc in the sky and nothing else like it; from the whole sky
     * otherwise, which is never wrong, only without shadows. {@code bodies}: the game's sun and moon; one that can be seen in
     * the picture is it, as its way across the sky is known exactly.
     */
    static Light light(int[] picture, Vector3fc... bodies) {
        float[] bright = new float[COARSE];
        for (int i = 0; i < TEXELS; i++) {
            int face = i / (SIZE * SIZE);
            bright[(face * HALF + i / SIZE % SIZE / 2) * HALF + i % SIZE / 2] += 0.25f * luminance(picture[i]);
        }
        List<Disc> discs = new ArrayList<>();
        float brightest = 0.0f;
        for (int size = 0; size < DISCS.length; size++) {
            for (Disc disc : spots(bright, size)) {
                discs.add(disc);
                brightest = Math.max(brightest, disc.brightness);
            }
        }
        for (Vector3fc body : bodies) {
            int texel = body.y() > 0.0f ? nearest(body) : -1;
            Disc seen = texel < 0 || IN_DISC[0][texel] == null ? null : disc(bright, texel, 0, mean(bright, IN_DISC[0][texel]));
            if (seen != null && seen.brightness > 0.75f * brightest && seen.standsOut > 0.5f * STANDS_OUT) {
                return new Light(raised(new Vector3f(body)), MOST_SHARE);
            }
        }
        discs.sort(java.util.Comparator.comparingDouble(Disc::weight).reversed());
        Disc first = discs.isEmpty() ? null : discs.getFirst();
        if (first == null || first.standsOut < STANDS_OUT || first.brightness < BRIGHT) {
            return Light.WHOLE_SKY;
        }
        Vector3f at = new Vector3f(WAYS[3 * first.middle], WAYS[3 * first.middle + 1], WAYS[3 * first.middle + 2]);
        for (Disc disc : discs) {
            if (cosine(disc.middle, at.x, at.y, at.z) < ELSEWHERE) {
                if (disc.weight() > SECOND * first.weight()) {
                    return Light.WHOLE_SKY;
                }
                break; // they are in order
            }
        }
        float floor = first.brightness * (1.0f - first.standsOut);
        float reach = (float) Math.cos(Math.toRadians(DISCS[first.size] * 1.4f + 1.0f));
        for (int i = 0; i < 4; i++) {
            centre(bright, floor, reach, at);
        }
        return new Light(raised(at),
            Math.min(LEAST_SHARE + (first.standsOut - STANDS_OUT) * 0.75f, MOST_SHARE));
    }

    /** The brightest spots of one size that have nothing brighter next to them. */
    private static List<Disc> spots(float[] bright, int size) {
        float[] discs = new float[COARSE];
        for (int i = 0; i < COARSE; i++) {
            discs[i] = IN_DISC[size][i] == null ? -1.0f : mean(bright, IN_DISC[size][i]);
        }
        List<Integer> alone = new ArrayList<>();
        for (int i = 0; i < COARSE; i++) {
            boolean highest = discs[i] > 0.0f;
            for (int j = 0; highest && j < NEAR_BY[i].length; j++) {
                highest = discs[NEAR_BY[i][j]] <= discs[i];
            }
            if (highest) {
                alone.add(i);
            }
        }
        alone.sort(java.util.Comparator.comparingDouble((Integer i) -> discs[i]).reversed());
        List<Disc> found = new ArrayList<>();
        for (int i : alone.subList(0, Math.min(alone.size(), SPOTS))) {
            found.add(disc(bright, i, size, discs[i]));
        }
        return found;
    }

    /** Looks at the two rings round a disc, each in eight parts. */
    private static Disc disc(float[] bright, int middle, int size, float brightness) {
        Vector3f at = new Vector3f(WAYS[3 * middle], WAYS[3 * middle + 1], WAYS[3 * middle + 2]);
        Vector3f side = at.cross(Math.abs(at.y) < 0.95f ? new Vector3f(0.0f, 1.0f, 0.0f) : new Vector3f(1.0f, 0.0f, 0.0f),
            new Vector3f()).normalize();
        Vector3f up = at.cross(side, new Vector3f());
        float edge = (float) Math.cos(Math.toRadians(DISCS[size] + 1.2f));
        float between = (float) Math.cos(Math.toRadians(DISCS[size] + 5.2f));
        float end = (float) Math.cos(Math.toRadians(DISCS[size] + 11.0f));
        float[] sum = new float[2 * SECTORS];
        int[] count = new int[2 * SECTORS];
        for (int i = 0; i < COARSE; i++) {
            float off = cosine(i, at.x, at.y, at.z);
            if (WAYS[3 * i + 1] > 0.0f && off <= edge && off > end) {
                double turn = Math.atan2(cosine(i, up.x, up.y, up.z), cosine(i, side.x, side.y, side.z)) / (2.0 * Math.PI) + 0.5;
                int part = Math.min((int) (turn * SECTORS), SECTORS - 1) + (off > between ? 0 : SECTORS);
                sum[part] += bright[i];
                count[part]++;
            }
        }
        float around = 0.0f;
        float uneven = 0.0f;
        for (int ring = 0; ring < 2; ring++) {
            float mean = 0.0f;
            float square = 0.0f;
            int parts = 0;
            for (int i = ring * SECTORS; i < (ring + 1) * SECTORS; i++) {
                if (count[i] > 0) {
                    float value = sum[i] / count[i];
                    mean += value;
                    square += value * value;
                    parts++;
                }
            }
            mean /= Math.max(parts, 1);
            around += 0.5f * mean;
            uneven = Math.max(uneven, (float) Math.sqrt(Math.max(square / Math.max(parts, 1) - mean * mean, 0.0f)));
        }
        return new Disc(middle, size, brightness, (brightness - around - UNEVEN * uneven) / (brightness + 0.02f));
    }

    private static float mean(float[] bright, int[] texels) {
        float sum = 0.0f;
        for (int i : texels) {
            sum += bright[i];
        }
        return texels.length == 0 ? 0.0f : sum / texels.length;
    }

    private static int nearest(Vector3fc way) {
        int best = 0;
        float least = -2.0f;
        for (int i = 0; i < COARSE; i++) {
            float off = cosine(i, way.x(), way.y(), way.z());
            if (off > least) {
                least = off;
                best = i;
            }
        }
        return best;
    }

    /** Moves a way to the middle of what is brighter than {@code floor} around it. */
    private static void centre(float[] bright, float floor, float reach, Vector3f at) {
        Vector3f sum = new Vector3f();
        for (int i = 0; i < COARSE; i++) {
            float over = (bright[i] - floor) * SOLID_ANGLE[i];
            if (over > 0.0f && WAYS[3 * i + 1] > 0.0f && cosine(i, at.x, at.y, at.z) > reach) {
                sum.add(WAYS[3 * i] * over, WAYS[3 * i + 1] * over, WAYS[3 * i + 2] * over);
            }
        }
        if (sum.lengthSquared() > 1.0e-12f) {
            at.set(sum.normalize());
        }
    }

    private static Vector3f raised(Vector3f way) {
        if (way.y < LOWEST) {
            float flat = (float) Math.sqrt((1.0f - LOWEST * LOWEST) / Math.max(way.x * way.x + way.z * way.z, 1.0e-6f));
            way.set(way.x * flat, LOWEST, way.z * flat);
        }
        return way.normalize();
    }

    private static float luminance(int abgr) {
        return 0.2126f * PackSky.linear((abgr & 255) / 255.0f) + 0.7152f * PackSky.linear((abgr >> 8 & 255) / 255.0f)
            + 0.0722f * PackSky.linear((abgr >> 16 & 255) / 255.0f);
    }

    /**
     * The light from one picture to the next. Clouds drift, stars blink and fireworks go off, and shadows that follow every one
     * of them swim: a small move is followed slowly, and a light somewhere else has to stay there a while before it is
     * believed. The old one then fades out before the new one fades in.
     */
    static final class Follower {
        /** How long a light has to be in its place, in seconds; a rocket's burst is gone by then. */
        private static final float BELIEVED = 2.0f;
        private static final float NEAR = (float) Math.cos(Math.toRadians(9.0));
        private static final float STILL = (float) Math.cos(Math.toRadians(1.0));
        /** Of what is left to go, a second: under a degree a frame at any frame rate, which is no jump (time_set.hpp). */
        private static final float TURN = 0.7f;
        private static final float FADE = 1.0f;

        private final Vector3f direction = new Vector3f(0.0f, 1.0f, 0.0f);
        private float share;
        private Light target = Light.WHOLE_SKY;
        private Light other;
        private float seen;

        /** Another sky: what was there before says nothing about it. */
        void restart(Light light) {
            this.direction.set(light.direction);
            this.share = 0.0f;
            this.target = new Light(light.direction, 0.0f);
            this.other = light;
            this.seen = 0.0f;
        }

        void look(Light light) {
            boolean where = light.direction.dot(this.target.direction) > NEAR;
            if (light.share <= 0.0f && this.target.share <= 0.0f || where && this.target.share > 0.0f && light.share > 0.0f) {
                this.target = light.share > 0.0f ? light : this.target;
                this.other = null;
            } else if (this.other == null || light.share <= 0.0f != this.other.share <= 0.0f
                || light.share > 0.0f && light.direction.dot(this.other.direction) <= NEAR) {
                this.other = light;
                this.seen = 0.0f;
            } else {
                this.other = light;
                if (this.seen >= BELIEVED) {
                    this.target = light.share > 0.0f ? light : new Light(this.target.direction, 0.0f);
                    this.other = null;
                }
            }
        }

        /** Where it is {@code seconds} later. */
        Light step(float seconds) {
            this.seen += seconds;
            boolean elsewhere = this.target.direction.dot(this.direction) < NEAR;
            if (elsewhere && this.share <= 0.0f) {
                this.direction.set(this.target.direction);
                elsewhere = false;
            }
            float goal = elsewhere ? 0.0f : this.target.share;
            float fade = FADE * Math.min(seconds, 0.1f);
            this.share += Math.clamp(goal - this.share, -fade, fade);
            if (!elsewhere && this.target.direction.dot(this.direction) < STILL) {
                this.direction.lerp(this.target.direction, Math.min(TURN * seconds, 0.05f)).normalize();
            }
            return new Light(new Vector3f(this.direction), this.share);
        }
    }
}
