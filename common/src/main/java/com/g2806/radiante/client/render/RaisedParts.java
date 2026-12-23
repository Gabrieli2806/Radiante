package com.g2806.radiante.client.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * What a resource pack says about the player models it draws out of player heads. Such a pack (emotes, characters
 * sitting in a vehicle) has the server summon one item display with a player's head for each limb, stretched to the
 * limb's shape and moved a multiple of a large distance up or down. Its core shader takes the multiple as the number
 * of the limb, moves the head back and gives each corner the texture coordinate it has on that limb. The tracer runs
 * no core shader, so without this the limbs stay a thousand blocks away. {@link RaisedPartModels} applies it.
 * <p>
 * The format is in docs/dev/raised-parts.md. This class is the data and the arithmetic, without the game.
 */
final class RaisedParts {

    static final int FORMAT = 1;
    /** Pixels of a side of a head's face in a skin, and how far right of the head its outer layer is. */
    private static final float FACE = 8.0f;
    private static final float OUTER_U = 32.0f;
    /** How far a corner may be from the net of a head, in pixels. */
    private static final float TOLERANCE = 0.01f;

    /** Where one layer of a limb is in the skin, in pixels. */
    record Net(float[] sidesX, float[] sidesY, float[] topX, float[] bottomX, float[] capsY) {
    }

    record Layers(Net inner, Net outer) {
    }

    /** A pixel of the skin. */
    record Texel(int x, int y) {
    }

    /**
     * @param wide null when the piece keeps the head's own texture coordinates
     * @param slim the arms of a slim skin, null when the piece does not tell the two apart
     * @param hideIfTransparent the piece is not drawn while this pixel is transparent, or null
     */
    record Part(@Nullable Layers wide, @Nullable Layers slim, @Nullable Texel hideIfTransparent) {
    }

    /**
     * The copy of the model only its own player is sent: what is left of it by the camera is not drawn, or in first
     * person the head would be seen from inside.
     */
    record OwnCopy(int offset, float hideRadius, float hideBelow, float hideAbove) {

        /** Whether a point is by the camera, given from it. */
        boolean hides(float x, float y, float z) {
            return x * x + z * z < this.hideRadius * this.hideRadius && y > -this.hideBelow && y < this.hideAbove;
        }
    }

    /** Text a shader of the active packs has to contain, for packs that ship no definition of their own. */
    record Detect(String shader, List<String> contains) {

        boolean matches(String source) {
            for (String text : this.contains) {
                if (!source.contains(text)) {
                    return false;
                }
            }
            return true;
        }
    }

    /** A piece recognised by its height. */
    record Match(RaisedParts rig, int number, Part part, boolean own, float raise) {
    }

    final float spacing;
    final int textureWidth;
    final int textureHeight;
    final @Nullable OwnCopy ownCopy;
    final @Nullable Detect detect;
    /** Skins whose pixels here are all black or transparent have slim arms; empty when the pack does not look. */
    final List<Texel> slimTexels;
    private final Map<Integer, Match> matches = new HashMap<>();

    private RaisedParts(float spacing, int textureWidth, int textureHeight, @Nullable OwnCopy ownCopy,
        @Nullable Detect detect, List<Texel> slimTexels, Map<Integer, Part> parts) {
        this.spacing = spacing;
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
        this.ownCopy = ownCopy;
        this.detect = detect;
        this.slimTexels = slimTexels;
        for (Map.Entry<Integer, Part> entry : parts.entrySet()) {
            int number = entry.getKey();
            this.matches.put(number, new Match(this, number, entry.getValue(), false, number * spacing));
        }
        if (ownCopy != null) {
            for (Map.Entry<Integer, Part> entry : parts.entrySet()) {
                int number = entry.getKey() + ownCopy.offset();
                this.matches.putIfAbsent(number, new Match(this, number, entry.getValue(), true, number * spacing));
            }
        }
    }

    /** The piece drawn at this height over the entity it belongs to, or null for anything that is not one. */
    @Nullable Match match(float height) {
        if (Math.abs(height) < Math.abs(this.spacing) * 0.5f) {
            return null;
        }
        return this.matches.get(Math.round(height / this.spacing));
    }

    /**
     * Gives the corners of one face of a head the texture coordinates of the same face of a limb. False, changing
     * nothing, when they are not those of a head's face. A face is taken whole because one corner alone does not say
     * which layer it is of (the right edge of the head's back is the left edge of the outer layer) nor whether it is
     * of a side or of the bottom, whose edges are at other places in a limb that is not as wide as it is deep.
     */
    static boolean remap(Layers layers, float[] us, float[] vs, int width, int height) {
        int count = us.length;
        float minU = Float.MAX_VALUE;
        float minV = Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            minU = Math.min(minU, us[i] * width);
            minV = Math.min(minV, vs[i] * height);
        }
        boolean outer = minU > OUTER_U - TOLERANCE;
        float left = outer ? OUTER_U : 0.0f;
        int firstColumn = cell(minU - left, 4);
        int firstRow = cell(minV, 2);
        if (firstColumn < 0 || firstRow < 0) {
            return false;
        }
        for (int i = 0; i < count; i++) {
            int column = cell(us[i] * width - left, 4);
            int row = cell(vs[i] * height, 2);
            if (column < 0 || row < 0 || column - firstColumn > 1 || row - firstRow > 1) {
                return false;
            }
        }
        boolean caps = firstRow == 0;
        if (caps && firstColumn != 1 && firstColumn != 2) {
            return false;
        }
        if (firstRow > 1 || firstColumn > 3) {
            return false;
        }
        Net net = outer ? layers.outer() : layers.inner();
        for (int i = 0; i < count; i++) {
            int column = cell(us[i] * width - left, 4);
            int row = cell(vs[i] * height, 2);
            float u = caps ? (firstColumn == 1 ? net.topX() : net.bottomX())[column - firstColumn]
                : net.sidesX()[column];
            float v = caps ? net.capsY()[row] : net.sidesY()[row - 1];
            us[i] = u / width;
            vs[i] = v / height;
        }
        return true;
    }

    /** The line of the head's net a coordinate is on, or -1. */
    private static int cell(float pixels, int last) {
        int cell = Math.round(pixels / FACE);
        return cell < 0 || cell > last || Math.abs(pixels - cell * FACE) > TOLERANCE ? -1 : cell;
    }

    /** Reads a definition; a {@link JsonParseException} says what is wrong with it. */
    static RaisedParts parse(JsonObject json) {
        int format = integer(json, "format");
        if (format != FORMAT) {
            throw new JsonParseException("format " + format + " is not known, this Radiante reads format " + FORMAT);
        }
        float spacing = number(json, "spacing");
        if (!Float.isFinite(spacing) || Math.abs(spacing) < 64.0f) {
            throw new JsonParseException("spacing has to be 64 blocks or more, up or down");
        }
        int width = 64;
        int height = 64;
        if (json.has("texture")) {
            float[] size = numbers(json.get("texture"), "texture", 2);
            width = (int) size[0];
            height = (int) size[1];
        }
        OwnCopy ownCopy = null;
        if (json.has("own_copy")) {
            JsonObject own = object(json.get("own_copy"), "own_copy");
            ownCopy = new OwnCopy(integer(own, "offset"), number(own, "hide_radius"), number(own, "hide_below"),
                number(own, "hide_above"));
        }
        Detect detect = null;
        if (json.has("detect")) {
            JsonObject object = object(json.get("detect"), "detect");
            List<String> contains = new ArrayList<>();
            for (JsonElement text : array(object.get("contains"), "detect.contains")) {
                contains.add(text.getAsString());
            }
            if (!object.has("shader") || contains.isEmpty()) {
                throw new JsonParseException("detect needs a shader and the texts it contains");
            }
            detect = new Detect(object.get("shader").getAsString(), List.copyOf(contains));
        }
        List<Texel> slimTexels = new ArrayList<>();
        if (json.has("slim_texels")) {
            for (JsonElement texel : array(json.get("slim_texels"), "slim_texels")) {
                slimTexels.add(texel(texel, "slim_texels", width, height));
            }
        }
        Map<Integer, Part> parts = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : object(json.get("parts"), "parts").entrySet()) {
            int number;
            try {
                number = Integer.parseInt(entry.getKey());
            } catch (NumberFormatException e) {
                throw new JsonParseException("part \"" + entry.getKey() + "\" is not a number");
            }
            if (number < 1) {
                throw new JsonParseException("part " + number + ": parts are numbered from 1");
            }
            String name = "part " + number;
            JsonObject part = object(entry.getValue(), name);
            JsonObject slim = part.has("slim") ? object(part.get("slim"), name + " slim") : null;
            parts.put(number, new Part(layers(part, name), slim == null ? null : layers(slim, name + " slim"),
                part.has("hide_if_transparent")
                    ? texel(part.get("hide_if_transparent"), name + " hide_if_transparent", width, height) : null));
        }
        return new RaisedParts(spacing, width, height, ownCopy, detect, List.copyOf(slimTexels), parts);
    }

    private static @Nullable Layers layers(JsonObject json, String name) {
        if (!json.has("inner") && !json.has("outer")) {
            return null;
        }
        return new Layers(net(json.get("inner"), name + " inner"), net(json.get("outer"), name + " outer"));
    }

    /** The box as Minecraft unfolds one (ModelPart.Cube), with any of its lines set apart. */
    private static Net net(JsonElement element, String name) {
        JsonObject json = object(element, name);
        float[] box = numbers(json.get("box"), name + " box", 5);
        float u = box[0];
        float v = box[1];
        float w = box[2];
        float h = box[3];
        float d = box[4];
        return new Net(
            line(json, "sides_x", name, new float[] {u, u + d, u + d + w, u + d + w + d, u + d + w + d + w}),
            line(json, "sides_y", name, new float[] {v + d, v + d + h}),
            line(json, "top_x", name, new float[] {u + d, u + d + w}),
            line(json, "bottom_x", name, new float[] {u + d + w, u + d + w + w}),
            line(json, "caps_y", name, new float[] {v, v + d}));
    }

    private static float[] line(JsonObject json, String key, String name, float[] box) {
        return json.has(key) ? numbers(json.get(key), name + " " + key, box.length) : box;
    }

    private static Texel texel(JsonElement element, String name, int width, int height) {
        float[] at = numbers(element, name, 2);
        if (at[0] < 0 || at[1] < 0 || at[0] >= width || at[1] >= height) {
            throw new JsonParseException(name + " is outside the texture");
        }
        return new Texel((int) at[0], (int) at[1]);
    }

    private static JsonObject object(@Nullable JsonElement element, String name) {
        if (element == null || !element.isJsonObject()) {
            throw new JsonParseException(name + " has to be an object");
        }
        return element.getAsJsonObject();
    }

    private static JsonArray array(@Nullable JsonElement element, String name) {
        if (element == null || !element.isJsonArray()) {
            throw new JsonParseException(name + " has to be a list");
        }
        return element.getAsJsonArray();
    }

    private static float number(JsonObject json, String key) {
        JsonElement element = json.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            throw new JsonParseException(key + " has to be a number");
        }
        return element.getAsFloat();
    }

    private static int integer(JsonObject json, String key) {
        return (int) number(json, key);
    }

    private static float[] numbers(@Nullable JsonElement element, String name, int count) {
        JsonArray list = array(element, name);
        if (list.size() != count) {
            throw new JsonParseException(name + " needs " + count + " numbers and has " + list.size());
        }
        float[] numbers = new float[count];
        for (int i = 0; i < count; i++) {
            numbers[i] = list.get(i).getAsFloat();
        }
        return numbers;
    }
}
