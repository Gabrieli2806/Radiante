package com.g2806.radiante.client.render;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4f;

/**
 * The camera tilted to a side, which Minecraft has no way to ask for: a vehicle on a wall, a boat in a wave. A server
 * says how far on the {@code radiante:camera_roll} channel, or a resource pack whose shaders read the angle from a fog
 * distance says which one in a small file (docs/dev/camera-roll.md). Without either nothing is tilted.
 */
public final class CameraRoll {

    private static final String FOLDER = "radiante/camera_roll";
    /** Smaller than this is a level camera, larger than half a turn an angle nobody meant. */
    private static final float LEAST = 0.0003f;
    private static final float MOST = (float) Math.PI;

    /** An angle to a side, and how far the view is turned up before it: the ground at a corner of the tilted view. */
    record Angle(float roll, float lean) {
        static final Angle LEVEL = new Angle(0.0f, 0.0f);

        boolean valid() {
            return Float.isFinite(this.roll) && Float.isFinite(this.lean) && Math.abs(this.roll) <= MOST
                && Math.abs(this.lean) <= MOST / 2.0f;
        }
    }

    /** Where a pack's shaders read the angle: {@code (distance - centre)} radians, with the other fog distance apart. */
    record Fog(boolean clouds, float centre, float min, float max, float lean) {

        static Fog parse(JsonObject json) {
            if (!json.has("format") || json.get("format").getAsInt() != 1) {
                throw new IllegalArgumentException("format is not 1");
            }
            String fog = json.get("fog").getAsString();
            if (!fog.equals("clouds_end") && !fog.equals("sky_end")) {
                throw new IllegalArgumentException("fog must be clouds_end or sky_end");
            }
            // As far to one side as to the other, unless each is named: a track over the ceiling goes further one way.
            float limit = json.has("limit") ? json.get("limit").getAsFloat() : 1.7f;
            Fog read = new Fog(fog.equals("clouds_end"), json.get("centre").getAsFloat(),
                json.has("min") ? json.get("min").getAsFloat() : -limit,
                json.has("max") ? json.get("max").getAsFloat() : limit,
                json.has("lean") ? json.get("lean").getAsFloat() : 0.0f);
            if (!Float.isFinite(read.centre) || !(read.min >= -2.0f * MOST && read.min <= 0.0f)
                || !(read.max >= 0.0f && read.max <= 2.0f * MOST) || !(read.min < read.max)
                || !(Math.abs(read.lean) <= 1.0f)) {
                throw new IllegalArgumentException("centre, limit, min, max or lean is out of range");
            }
            return read;
        }

        Angle angle(float skyEnd, float cloudEnd) {
            float roll = (this.clouds ? cloudEnd : skyEnd) - this.centre;
            // Water, lava and blindness write the same distance in both: fog, not an angle.
            if (!(roll >= this.min && roll <= this.max) || Math.abs(skyEnd - cloudEnd) < 0.01f) {
                return Angle.LEVEL;
            }
            return new Angle(roll, this.lean * Math.abs((float) Math.sin(roll)));
        }
    }

    private static volatile Fog fog;
    /** The last the server sent, from whichever thread its packets are read on; null when it has not spoken here. */
    private static volatile Angle sent;
    private static Angle before = Angle.LEVEL;
    private static Angle now = Angle.LEVEL;
    private static boolean spoken;
    private static Object level;

    private CameraRoll() {
    }

    /** Reads the packs' definition again; the pack on top decides. */
    static void reload(ResourceManager resources) {
        List<Fog> found = new ArrayList<>();
        Map<Identifier, Resource> files = resources.listResources(FOLDER, id -> id.getPath().endsWith(".json"));
        for (Map.Entry<Identifier, Resource> file : files.entrySet()) {
            try (Reader reader = file.getValue().openAsReader()) {
                found.add(Fog.parse(JsonParser.parseReader(reader).getAsJsonObject()));
                RadianteRenderer.LOGGER.info("Camera tilt read from a resource pack's fog: {} from {}", file.getKey(),
                    file.getValue().sourcePackId());
            } catch (IOException | RuntimeException e) {
                RadianteRenderer.LOGGER.warn("{} of {} is left out: {}", file.getKey(),
                    file.getValue().sourcePackId(), e.getMessage());
            }
        }
        fog = found.isEmpty() ? null : found.getFirst();
    }

    /** What the server sent. Any thread. */
    public static void receive(CameraRollPayload payload) {
        Angle angle = new Angle(payload.roll(), payload.lean());
        if (angle.valid()) {
            sent = angle;
        }
    }

    /** Moves on to the last angle sent, a tick at a time, as Minecraft does with everything a server moves. */
    public static void tick(Minecraft minecraft) {
        if (minecraft.level != level) {
            level = minecraft.level;
            // Another world, or another server behind the same proxy: whoever is there now has to say so again.
            sent = null;
            spoken = false;
            before = now = Angle.LEVEL;
            return;
        }
        Angle last = sent;
        before = now;
        if (last != null) {
            now = last;
            spoken = true;
        }
    }

    /** The turn of the view that goes in front of the camera's own, or null while it is level. */
    static Matrix4f turn(FogData fogData, float partialTick) {
        Angle angle;
        Fog read = fog;
        if (spoken) {
            // The short way round, so that a loop past half a turn does not spin back.
            float way = (float) Math.IEEEremainder(now.roll - before.roll, 2.0 * Math.PI);
            angle = new Angle(before.roll + way * partialTick,
                before.lean + (now.lean - before.lean) * partialTick);
        } else if (read != null) {
            angle = read.angle(fogData.skyEnd, fogData.cloudEnd);
        } else {
            return null;
        }
        return matrix(angle);
    }

    static Matrix4f matrix(Angle angle) {
        if (Math.abs(angle.roll) < LEAST && Math.abs(angle.lean) < LEAST) {
            return null;
        }
        return new Matrix4f().rotateZ(angle.roll).rotateX(-angle.lean);
    }
}
