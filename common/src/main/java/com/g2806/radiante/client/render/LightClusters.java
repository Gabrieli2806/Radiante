package com.g2806.radiante.client.render;

import java.util.Arrays;

/**
 * The glowing faces of one model gathered into a few lights: faces that look the same way and lie close together are
 * one light, just in front of them. A light for every face of a hat made of thirty glowing crystals would fill the
 * list of lights with specks nobody could tell apart. Worked out once for a model, in its own space: done again where
 * the model stands each frame, the rounding made two equal headlights change places as a kart moved, and what the
 * denoiser had gathered for one light went to the other. Plain arithmetic.
 */
final class LightClusters {

    /** The most lights one model casts: a vehicle's two headlights and its tail lights. */
    static final int MAX_LIGHTS = 4;
    private static final int MAX_GATHERED = 32;
    /** How close, in blocks, two faces are to be one light, and how much alike they face (cosine). */
    private static final float NEAR = 0.6f;
    private static final float ALIKE = 0.7f;
    /** How near in brightness: a dim ornament between two headlights must not make one faint light of the three. */
    private static final float AS_BRIGHT = 0.75f;
    /** Lit faces of this area (four by four pixels of a block) or more at level 15 light like a torch. */
    private static final float FULL_AREA = 0.0625f;
    /** The most all of a model's lights add up to, in torches: a hat must not light a hall. */
    private static final float MODEL_MAX = 1.5f;
    /** Fainter than this, in torches, a light is not worth its place in the list. */
    private static final float MIN_STRENGTH = 0.01f;
    private static final float MIN_RADIUS = 0.05f;
    private static final float MAX_RADIUS = 0.23f;
    private static final float MAX_ROUND_RADIUS = 0.5f;
    /** How far in front of its faces a light stands, past its radius: inside them, they would shut it in. */
    private static final float CLEARANCE = 0.03f;

    /**
     * What makes a light a lamp that throws a beam ahead: its faces this bright, and flat, with next to them no glowing
     * face looking sideways of more than this share of theirs. A cube of light, a crystal or a flame shines all round.
     */
    private static final float BEAM_LEVEL = 0.85f;
    private static final float BEAM_FLAT = 0.6f;
    private static final float SIDEWAYS = 0.5f;

    /** Once finished: the middle of its faces, the way they look (length 1), its colour with the brightest channel 1. */
    static final class Light {
        float x, y, z;
        float normalX, normalY, normalZ;
        float red, green, blue;
        /** The faces' area, each counted by the square of its level: what the sums above are weighted by. */
        float weight;
        float area;
        boolean beam;
        /** Faces looking several ways, a glowing cube: one light at its middle that shines all round. */
        boolean round;

        void join(Light other) {
            this.x += other.x;
            this.y += other.y;
            this.z += other.z;
            this.red += other.red;
            this.green += other.green;
            this.blue += other.blue;
            this.weight += other.weight;
            this.area += other.area;
            this.round = true;
        }
    }

    private final Light[] lights = new Light[MAX_GATHERED];
    private int count;

    /** Adds a face by its centre, unit normal, area in square blocks, glow (0 to 1) and colour (0 to 1). */
    void add(float x, float y, float z, float normalX, float normalY, float normalZ, float area, float level,
        float red, float green, float blue) {
        float weight = area * level * level;
        if (!(weight > 0.0f) || !Float.isFinite(weight + x + y + z + normalX + normalY + normalZ)) {
            return;
        }
        Light light = null;
        for (int i = 0; i < this.count && light == null; i++) {
            Light other = this.lights[i];
            float dx = other.x / other.weight - x;
            float dy = other.y / other.weight - y;
            float dz = other.z / other.weight - z;
            float alike = (other.normalX * normalX + other.normalY * normalY + other.normalZ * normalZ)
                / length(other.normalX, other.normalY, other.normalZ);
            float brightness = level / (float) Math.sqrt(other.weight / other.area);
            if (alike > ALIKE && dx * dx + dy * dy + dz * dz < NEAR * NEAR && brightness > AS_BRIGHT
                && brightness < 1.0f / AS_BRIGHT) {
                light = other;
            }
        }
        if (light == null) {
            if (this.count == MAX_GATHERED) {
                return;
            }
            light = new Light();
            this.lights[this.count++] = light;
        }
        light.x += x * weight;
        light.y += y * weight;
        light.z += z * weight;
        light.normalX += normalX * weight;
        light.normalY += normalY * weight;
        light.normalZ += normalZ * weight;
        light.red += red * weight;
        light.green += green * weight;
        light.blue += blue * weight;
        light.weight += weight;
        light.area += area;
    }

    /** What was gathered as lights: the lamps that throw a beam, then the others, the strongest first of each. */
    Light[] finish() {
        for (int i = 0; i < this.count; i++) {
            this.lights[i].beam = isLamp(this.lights[i]);
        }
        joinCubes();
        Light[] kept = Arrays.copyOf(this.lights, this.count);
        // Stable: of two alike, the one the model lists first.
        Arrays.sort(kept, (a, b) -> a.beam != b.beam ? (a.beam ? -1 : 1) : Float.compare(b.weight, a.weight));
        kept = Arrays.copyOf(kept, Math.min(kept.length, MAX_LIGHTS));
        for (Light light : kept) {
            light.x /= light.weight;
            light.y /= light.weight;
            light.z /= light.weight;
            float facing = light.round ? 0.0f : 1.0f / length(light.normalX, light.normalY, light.normalZ);
            light.normalX *= facing;
            light.normalY *= facing;
            light.normalZ *= facing;
            // The brightest channel at full: how strong the light is, its level says.
            float brightest = Math.max(light.red, Math.max(light.green, light.blue));
            float scale = brightest > 0.0f ? 1.0f / brightest : 0.0f;
            light.red *= scale;
            light.green *= scale;
            light.blue *= scale;
        }
        this.count = 0;
        return kept;
    }

    /** How strong a light is, in torches, with its model drawn this many times its size; 0 when not worth casting. */
    static float strength(Light light, float scale) {
        // Of a cube, about a third of the faces look at any one place.
        float area = light.area * scale * scale * (light.round ? 1.0f / 3.0f : 1.0f);
        float strength = light.weight / light.area * (float) Math.sqrt(Math.min(area / FULL_AREA, 1.0f));
        return strength < MIN_STRENGTH ? 0.0f : strength;
    }

    /** What to multiply the strength of each of a model's lights by, for all of them to stay within MODEL_MAX. */
    static float dimming(Light[] lights, float scale) {
        float total = 0.0f;
        for (Light light : lights) {
            total += strength(light, scale);
        }
        return total > MODEL_MAX ? MODEL_MAX / total : 1.0f;
    }

    static float radius(Light light, float scale) {
        if (light.round) {
            // Out to the cube's corners: its own faces must not stand between the light and what it lights.
            return Math.clamp((float) Math.sqrt(light.area / 6.0f) * scale * 0.87f, MIN_RADIUS, MAX_ROUND_RADIUS);
        }
        return Math.clamp((float) Math.sqrt(light.area) * scale * 0.5f, MIN_RADIUS, MAX_RADIUS);
    }

    /** How far in front of its faces a light of this radius stands; a cube's is at its middle. */
    static float distance(Light light, float radius) {
        return light.round ? 0.0f : radius + CLEARANCE;
    }

    /**
     * Joins the faces of a glowing cube into one light. Each a light of its own, the six of an exhaust and the six of
     * another filled the list, and the headlights at the other end of the model were left out. A lamp's rim is
     * dropped: the lamp shines all round as well as ahead.
     */
    private void joinCubes() {
        int left = 0;
        for (int i = 0; i < this.count; i++) {
            Light light = this.lights[i];
            boolean joined = false;
            for (int j = 0; j < this.count && !light.beam && !joined; j++) {
                joined = this.lights[j].beam && this.lights[j].area > light.area && near(light, this.lights[j]);
            }
            for (int j = 0; j < left && !light.beam && !joined; j++) {
                Light other = this.lights[j];
                if (!other.beam && near(light, other)) {
                    other.join(light);
                    joined = true;
                }
            }
            if (!joined) {
                this.lights[left++] = light;
            }
        }
        this.count = left;
    }

    private static boolean near(Light a, Light b) {
        float dx = a.x / a.weight - b.x / b.weight;
        float dy = a.y / a.weight - b.y / b.weight;
        float dz = a.z / a.weight - b.z / b.weight;
        return dx * dx + dy * dy + dz * dz < NEAR * NEAR;
    }

    /**
     * Whether a face looks into another part of the model, such as the back of a lamp set in a body: the first thing
     * straight ahead of it is the inside of a face. Faces are 12 numbers each: a corner, the two edges from it, and the
     * way it looks.
     */
    static boolean looksInside(float[] faces, float x, float y, float z, float normalX, float normalY, float normalZ) {
        float nearest = Float.MAX_VALUE;
        boolean inside = false;
        for (int i = 0; i + 11 < faces.length; i += 12) {
            float facing = faces[i + 9] * normalX + faces[i + 10] * normalY + faces[i + 11] * normalZ;
            if (Math.abs(facing) < 1.0e-4f) {
                continue;
            }
            float dx = faces[i] - x;
            float dy = faces[i + 1] - y;
            float dz = faces[i + 2] - z;
            float ahead = (dx * faces[i + 9] + dy * faces[i + 10] + dz * faces[i + 11]) / facing;
            // A front at the same place as a back (a flat element has both) is what is met.
            if (ahead < 1.0e-4f || ahead > nearest + 1.0e-4f || ahead > nearest - 1.0e-4f && facing > 0.0f) {
                continue;
            }
            float px = normalX * ahead - dx;
            float py = normalY * ahead - dy;
            float pz = normalZ * ahead - dz;
            if (within(px, py, pz, faces, i + 3) && within(px, py, pz, faces, i + 6)) {
                nearest = Math.min(nearest, ahead);
                inside = facing > 0.0f;
            }
        }
        return inside;
    }

    /** Whether a point of a rectangle, from its corner, is within the length of one of its edges. */
    private static boolean within(float x, float y, float z, float[] faces, int edge) {
        float along = x * faces[edge] + y * faces[edge + 1] + z * faces[edge + 2];
        return along >= 0.0f && along <= faces[edge] * faces[edge] + faces[edge + 1] * faces[edge + 1]
            + faces[edge + 2] * faces[edge + 2];
    }

    private boolean isLamp(Light lamp) {
        if (lamp.weight < BEAM_LEVEL * BEAM_LEVEL * lamp.area) {
            return false;
        }
        float facing = length(lamp.normalX, lamp.normalY, lamp.normalZ);
        for (int i = 0; i < this.count; i++) {
            Light other = this.lights[i];
            float dx = other.x / other.weight - lamp.x / lamp.weight;
            float dy = other.y / other.weight - lamp.y / lamp.weight;
            float dz = other.z / other.weight - lamp.z / lamp.weight;
            float alike = (other.normalX * lamp.normalX + other.normalY * lamp.normalY + other.normalZ * lamp.normalZ)
                / (facing * length(other.normalX, other.normalY, other.normalZ));
            if (Math.abs(alike) < SIDEWAYS && dx * dx + dy * dy + dz * dz < NEAR * NEAR
                && other.weight > lamp.weight * BEAM_FLAT) {
                return false;
            }
        }
        return true;
    }

    private static float length(float x, float y, float z) {
        return Math.max((float) Math.sqrt(x * x + y * y + z * z), 1.0e-6f);
    }
}
