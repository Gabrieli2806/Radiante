package com.g2806.radiante.client.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * An item that carries its first person animation in its own texture, as a resource pack's item shader plays it
 * (docs/dev/baked-items.md). The pack says in a small file which marker its textures have and what the codes in the tint
 * mean; the layout of the texture is the format's. Nothing here touches the game, so it is tested without one.
 */
final class BakedItem {

    static final int WIDE = 512;
    private static final int ART = 128;
    private static final int DATA = 384;
    private static final int SIGN = 0xC5;
    private static final int POSES = 16;
    private static final int MUZZLE = 40;
    private static final int FLASH = 9;
    private static final int ACTIONS = 64;
    private static final int SLOT = 20;
    private static final int VERTS = 324;
    private static final int AIM = 1;
    private static final int RUN = 2;
    private static final int LOW = 3;

    /** The pixels of an item's texture, 0xRRGGBB, from its top left corner. */
    interface Pixels {
        int width();

        int height();

        int rgb(int x, int y);
    }

    /** What a code of the tint says. {@code leaving}: the way back out of a move, from 0 to 1 thirds of a step in. */
    record State(int action, int from, int to, float shift, boolean leaving) {
    }

    /** Where a corner goes, in the view's space, and which way its face looks. */
    static final class Corner {
        final Vector3f position = new Vector3f();
        final Vector3f normal = new Vector3f();
        boolean glows;
    }

    private record Frame(Vector3f t, Quaternionf q, float s) {
        static Frame none(float s) {
            return new Frame(new Vector3f(), new Quaternionf(), s);
        }
    }

    private final int[] marker = new int[2];
    private final int cycle;
    private final State[] states = new State[128];

    private BakedItem(int cycle) {
        this.cycle = cycle;
    }

    /** Reads a definition; throws with the reason when it cannot be used. */
    static BakedItem parse(JsonObject json) {
        if (!json.has("format") || json.get("format").getAsInt() != 1) {
            throw new IllegalArgumentException("format is not 1");
        }
        int cycle = json.has("cycle") ? json.get("cycle").getAsInt() : 240;
        if (cycle < 41 || cycle > 256 || 24000 % cycle != 0) {
            throw new IllegalArgumentException("cycle must be a divisor of 24000 from 41 to 256");
        }
        BakedItem item = new BakedItem(cycle);
        JsonArray marker = json.getAsJsonArray("marker");
        if (marker == null || marker.size() != 6) {
            throw new IllegalArgumentException("marker must be six numbers from 0 to 255");
        }
        for (int i = 0; i < 6; i++) {
            int value = marker.get(i).getAsInt();
            if (value < 0 || value > 255) {
                throw new IllegalArgumentException("marker must be six numbers from 0 to 255");
            }
            item.marker[i / 3] = item.marker[i / 3] << 8 | value;
        }
        for (JsonElement element : json.getAsJsonArray("codes")) {
            JsonObject code = element.getAsJsonObject();
            int first = code.get("code").getAsInt();
            int count = number(code, "count", 1);
            int from = number(code, "from", 0);
            State state = new State(number(code, "action", 0), from, number(code, "to", from), number(code, "shift", 0),
                code.has("leaving") && code.get("leaving").getAsBoolean());
            if (first < 0 || count < 1 || first + count > 128 || state.action < 0 || state.action > 12 || state.from < 0
                || state.from > 3 || state.to < 0 || state.to > 3) {
                throw new IllegalArgumentException("code " + first + " is out of range");
            }
            for (int i = 0; i < count; i++) {
                item.states[first + i] = new State(state.action, state.from, state.to, state.shift + i, state.leaving);
            }
        }
        if (item.states[0] == null) {
            throw new IllegalArgumentException("code 0, the item at rest, is missing");
        }
        return item;
    }

    private static int number(JsonObject json, String key, int otherwise) {
        return json.has(key) ? json.get(key).getAsInt() : otherwise;
    }

    /** Whether a texture is one of these. */
    boolean matches(Pixels pixels) {
        return pixels.width() == WIDE && pixels.height() == WIDE && at(pixels, 0) == this.marker[0]
            && at(pixels, 1) == this.marker[1];
    }

    /**
     * Places a corner. {@code u}, {@code v}: its pixel in the texture. {@code seen}: where the game put it, in the view's
     * space. {@code ticks}: the game's time of day, 0 to 24000. False when the corner is not one of an animated model's.
     */
    boolean place(Pixels pixels, int u, int v, int tint, Vector3f seen, float ticks, Corner out) {
        if (u < 0 || v < 0 || u >= WIDE || v + 2 * ART >= WIDE) {
            return false;
        }
        int a = pixels.rgb(u, v + ART);
        int b = pixels.rgb(u, v + 2 * ART);
        int br = b >> 16 & 255;
        int bg = b >> 8 & 255;
        // Its own place in the texture, and a sum over that and its number.
        if ((a & 255) != SIGN || (a >> 8 & 0xFFFF) != v * WIDE + u
            || (b & 255) != (u * 3 + v * 5 + br * 7 + bg * 11 + 29 & 255)) {
            return false;
        }
        int n = VERTS + 3 * (br * 256 + bg);
        int vx = at(pixels, n);
        int vy = at(pixels, n + 1);
        int vz = at(pixels, n + 2);
        Vector3f p = new Vector3f(number(vx), number(vy), number(vz)).div(512.0f);
        Vector3f normal = octahedral(vz & 255);
        int bone = vx & 255;
        int flags = vy & 255;

        int value = 32767 - ((tint >> 16 & 31) << 10 | (tint >> 8 & 31) << 5 | tint & 31);
        State state = this.states[value & 127];
        if (state == null) {
            state = this.states[0];
        }
        float t = mod(ticks - (value >> 7), this.cycle);
        // A clock a little behind the server's sees the start of a move, not the end of one of minutes ago.
        if (t > this.cycle - 40) {
            t = 0.0f;
        }
        if ((tint >> 16 & 32) == 0) {
            t *= 0.25f;
        }
        float shift = state.shift;
        float leave = 1.0f;
        if (state.leaving) {
            float at8 = (float) Math.floor(t / 8.0f);
            leave = 1.0f - smooth(clamp((t - 8.0f * at8 - 1.0f) / 3.0f));
            t = (at8 + shift / 3.0f) * 2.5f;
            shift = 0.0f;
        }

        float scale = number(at(pixels, 5)) / 8192.0f / 16.0f;
        Vector3f centre = vector(pixels, 2).div(8192.0f);
        Vector3f pivot = vector(pixels, 9).div(512.0f);
        boolean sight = state.from == AIM || state.to == AIM;
        float lasts = state.from == LOW || state.to == LOW ? 6.0f : number(at(pixels, sight ? 12 : 13)) / 256.0f;
        float k = state.from == state.to ? 1.0f : smooth(clamp((t - shift) / Math.max(lasts, 0.01f)));
        Frame pose = mix(pose(pixels, state.from), pose(pixels, state.to), k);
        float aim = (state.from == AIM ? 1.0f - k : 0.0f) + (state.to == AIM ? k : 0.0f);
        float run = (state.from == RUN ? 1.0f - k : 0.0f) + (state.to == RUN ? k : 0.0f);
        float mid = 4.0f * k * (1.0f - k);

        // What the game added (the bob, the lag of a turn): next to nothing of it is left while aiming.
        Vector3f rest = (flags & 12) != 0 ? vector(pixels, 6).div(512.0f) : new Vector3f(p);
        Vector3f sway = new Vector3f(seen).sub(new Vector3f(rest).sub(8.0f, 8.0f, 8.0f).mul(scale).add(centre));
        if (sway.x < -centre.x) {
            sway.x += 2.0f * centre.x; // the main hand is the left one
        }
        sway.mul(Math.min(1.0f, 0.45f / Math.max(sway.length(), 1.0e-4f)) * lerp(lerp(0.8f, 1.5f, run), 0.05f, aim));

        if ((flags & 1) != 0) {
            p.y += (float) ((0.10 + (state.action != 0 ? 0.32 * Math.exp(-0.35 * t) : 0.0))
                * Math.sin(ticks * 0.5235988 + p.x * 1.7 + p.z * 1.1));
        }
        if (bone == FLASH) {
            Vector3f muzzle = vector(pixels, MUZZLE).div(512.0f);
            float turn = ((value >> 7) * 7 % 5 - 2.0f) * 0.10f;
            Vector3f e = new Vector3f(p).sub(muzzle).mul(lerp(0.8f, 1.0f, aim));
            float cos = (float) Math.cos(turn);
            float sin = (float) Math.sin(turn);
            p.set(e.x * cos - e.y * sin, e.x * sin + e.y * cos, e.z).add(muzzle);
        }
        if (bone > 1) {
            Frame f = bone(pixels, state.action, bone, t);
            f = mix(Frame.none(f.s), f, leave);
            float size = state.action == 0 && (flags & 4) != 0 ? 0.0f : f.s;
            f.q.transform(p.mul(size)).add(f.t);
            f.q.transform(normal);
        }
        Frame whole = mix(bone(pixels, state.action, 0, t), bone(pixels, state.action, 1, t), aim);
        whole = mix(Frame.none(whole.s), whole, leave);
        whole.q.transform(p).add(whole.t);
        whole.q.transform(normal);

        double beat = ticks * 6.2831853;
        float breath = number(at(pixels, 14)) / 1024.0f * (1.0f - 0.8f * aim) * (1.0f - run);
        Quaternionf tilt = new Quaternionf((float) (0.004 * Math.sin(beat / 80.0)) * breath, 0.0f,
            -0.045f * mid + run * 0.05f * (float) Math.sin(beat / 12.0), 1.0f).normalize();
        Vector3f q = p.sub(pivot).mul(scale);
        tilt.transform(q);
        pose.q.transform(q).add(pose.t).add(sway);
        q.x += (float) (0.0016 * Math.sin(beat / 160.0)) * breath + run * 0.022f * (float) Math.sin(beat / 12.0);
        q.y += (float) (0.0030 * Math.sin(beat / 80.0)) * breath - 0.014f * mid
            - run * 0.020f * (float) Math.abs(Math.cos(beat / 12.0));
        out.position.set(q);
        pose.q.transform(normal);
        out.normal.set(normal);
        out.glows = (flags & 2) != 0;
        return true;
    }

    private static Frame pose(Pixels pixels, int index) {
        Vector3f t = vector(pixels, POSES + 6 * index).div(8192.0f);
        Vector3f q = vector(pixels, POSES + 6 * index + 3).div(32767.0f);
        return new Frame(t, new Quaternionf(q.x, q.y, q.z, (float) Math.sqrt(Math.max(0.0, 1.0 - q.lengthSquared()))), 1.0f);
    }

    private static Frame key(Pixels pixels, int n) {
        int x = at(pixels, n);
        int a = at(pixels, n + 3);
        Vector3f t = vector(pixels, n).div(512.0f);
        Vector3f v = vector(pixels, n + 3).div(32767.0f);
        float w = (float) Math.sqrt(Math.max(0.0, 1.0 - v.lengthSquared()));
        return new Frame(t, new Quaternionf(v.x, v.y, v.z, (a & 255) == 1 ? -w : w), (x & 255) / 64.0f);
    }

    /** Where a piece is so many ticks into a move. */
    private static Frame bone(Pixels pixels, int action, int bone, float t) {
        int head = ACTIONS + SLOT * action;
        int h = at(pixels, head + 4 + bone);
        int kind = h & 255;
        if (kind == 0) {
            return Frame.none(1.0f);
        }
        int first = h >> 8 & 0xFFFF;
        if (kind == 1) {
            return key(pixels, first);
        }
        int last = Math.max((int) number(at(pixels, head + 2)) - 1, 1);
        float x = Math.clamp(t * number(at(pixels, head + 1)) / 128.0f, 0.0f, (float) last);
        int i = Math.min((int) x, last - 1);
        return mix(key(pixels, first + 6 * i), key(pixels, first + 6 * i + 6), x - i);
    }

    private static Frame mix(Frame a, Frame b, float k) {
        float sign = a.q.dot(b.q) < 0.0f ? -1.0f : 1.0f;
        Quaternionf q = new Quaternionf(lerp(a.q.x, sign * b.q.x, k), lerp(a.q.y, sign * b.q.y, k),
            lerp(a.q.z, sign * b.q.z, k), lerp(a.q.w, sign * b.q.w, k)).normalize();
        return new Frame(new Vector3f(a.t).lerp(b.t, k), q, lerp(a.s, b.s, k));
    }

    /** The n-th pixel of the data; black past its end, which a damaged texture may ask for. */
    private static int at(Pixels pixels, int n) {
        int y = DATA + n / WIDE;
        return n < 0 || y >= WIDE ? 0 : pixels.rgb(n % WIDE, y) & 0xFFFFFF;
    }

    private static float number(int rgb) {
        return (rgb >> 8 & 0xFFFF) - 32768;
    }

    private static Vector3f vector(Pixels pixels, int n) {
        return new Vector3f(number(at(pixels, n)), number(at(pixels, n + 1)), number(at(pixels, n + 2)));
    }

    private static Vector3f octahedral(int b) {
        float x = ((b >> 4) - 7.0f) / 7.0f;
        float y = ((b & 15) - 7.0f) / 7.0f;
        float z = 1.0f - Math.abs(x) - Math.abs(y);
        if (z < 0.0f) {
            float turned = (1.0f - Math.abs(y)) * (x >= 0.0f ? 1.0f : -1.0f);
            y = (1.0f - Math.abs(x)) * (y >= 0.0f ? 1.0f : -1.0f);
            x = turned;
        }
        return new Vector3f(x, y, z).normalize();
    }

    private static float smooth(float k) {
        return k * k * (3.0f - 2.0f * k);
    }

    private static float clamp(float x) {
        return Math.clamp(x, 0.0f, 1.0f);
    }

    private static float lerp(float a, float b, float k) {
        return a + (b - a) * k;
    }

    private static float mod(float x, float y) {
        return x - y * (float) Math.floor(x / y);
    }
}
