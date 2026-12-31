package com.g2806.radiante.client.render;

import com.g2806.radiante.client.AndroidSupport;
import com.g2806.radiante.client.option.Options;
import com.g2806.radiante.client.proxy.vulkan.TextureProxy;
import com.g2806.radiante.compat.VersionCompat;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * The sky of a resource pack in place of Radiante's own. A pack draws it in a core shader, which Radiante never runs, so it is
 * had in one of two ways:
 *
 * <ul>
 * <li>As Minecraft draws it, a picture of which SkyCapture takes wherever it is not the game's own sky. It needs nothing of
 * the pack, and where the light in it comes from is read out of the picture (SkyPicture).
 * <li>With a GLSL function of the pack's, named in a small file, which may also say when it shows and where its light comes
 * from (docs/dev/pack-sky.md). A file without a function only says these things about the picture.
 * </ul>
 *
 * <p>Both are drawn onto the same faces by one shader of its own (native/src/prism/render/pack_sky.cpp). A function that cannot
 * be compiled is named in the log, and the picture is used instead.
 */
public final class PackSky {

    private static final String FOLDER = "radiante/sky";
    /** WorldUBO's and SkyUBO's sky type of a sky a pack draws, after vanilla's none, overworld and end. */
    static final int SKY_TYPE = 3;
    private static final int VK_FORMAT_R16G16B16A16_SFLOAT = 97;
    /** A world's skybox as its dimension type names it. */
    private static final Set<String> SKYBOXES = Set.of("none", "overworld", "end");
    private static final int MOST_INCLUDES = 64;
    /** Texels along a face of a picture nobody gave a size: a view of 70 degrees at 1080 lines has about as many. */
    private static final int PICTURE_PIXELS = 768;
    private static final int PHONE_PICTURE_PIXELS = 384;
    /** What the faces are drawn from (the shader's radianteSky.work); nothing, and the game's own sky stays. */
    private static final int NOTHING = -1;
    private static final int FUNCTION = 0;
    private static final int PICTURE = 2;
    /** Where the numbers of the skies the packs have no file for begin, past those of any file. */
    private static final int UNNAMED = 1000;
    private static final Pattern INCLUDE =
        Pattern.compile("^\\s*#\\s*(?:include|moj_import)\\s*[<\"]([a-z0-9_.:/-]+)[>\"].*$");
    private static final Pattern DROPPED = Pattern.compile("^\\s*#\\s*(?:version|extension)\\b.*$");
    private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    /** Which fog distance has the signal, and which values of it are one. */
    record Signal(boolean clouds, float min, float max, float apart) {

        /** The signal, or NaN while there is none: water, lava and blindness write both distances alike. */
        float read(float skyEnd, float cloudEnd) {
            float value = this.clouds ? cloudEnd : skyEnd;
            return value > this.min && value < this.max && Math.abs(skyEnd - cloudEnd) > this.apart ? value : Float.NaN;
        }
    }

    /** Where the light comes from at one point of a sky, how much of it, and in what colour (null: the game's). */
    record Key(float at, Vector3fc direction, float share, Vector3fc color) {
    }

    /** The light over one stretch of the signal, which is one sky from its beginning to its end. */
    record Light(float from, float to, List<Key> keys) {

        /** Between the two keys around the signal; before the first and after the last, as they are. */
        Key at(float signal) {
            float at = this.to > this.from ? Math.clamp((signal - this.from) / (this.to - this.from), 0.0f, 1.0f) : 0.0f;
            Key before = this.keys.getFirst();
            for (Key key : this.keys) {
                if (key.at >= at) {
                    float span = key.at - before.at;
                    return span <= 0.0f ? key : between(before, key, (at - before.at) / span);
                }
                before = key;
            }
            return before;
        }

        private static Key between(Key a, Key b, float part) {
            Vector3f way = a.direction.lerp(b.direction, part, new Vector3f());
            // From one side of the sky straight to the other there is no way between.
            Vector3fc direction = way.lengthSquared() < 1.0e-4f ? (part < 0.5f ? a.direction : b.direction) : way.normalize();
            Vector3fc color = a.color == null || b.color == null ? (part < 0.5f ? a.color : b.color)
                : a.color.lerp(b.color, part, new Vector3f());
            return new Key(0.0f, direction, a.share + (b.share - a.share) * part, color);
        }
    }

    /**
     * {@code skyboxes}: what stands in for the signal in a world with that skybox while the fog has none, for a pack that
     * draws the End's own sky, say, which no fog distance announces. {@code function} null: Minecraft's picture of the sky is
     * used. {@code automatic}: that picture is also used where this says nothing.
     */
    record Definition(Signal signal, Map<String, Float> skyboxes, String shader, String function, int pixels,
                      boolean smooth, boolean automatic, List<Light> lights) {

        /** What the function is to be given now, or NaN for the game's own sky. */
        float now(float skyEnd, float cloudEnd, String skybox, boolean skyHidden) {
            float value = this.signal == null ? Float.NaN : this.signal.read(skyEnd, cloudEnd);
            return Float.isNaN(value) && !skyHidden ? this.skyboxes.getOrDefault(skybox, Float.NaN) : value;
        }

        static Definition parse(JsonObject json) {
            if (!json.has("format") || json.get("format").getAsInt() != 1) {
                throw new IllegalArgumentException("format is not 1");
            }
            Signal signal = json.has("signal") ? signal(json.getAsJsonObject("signal")) : null;
            Map<String, Float> skyboxes = new HashMap<>();
            if (json.has("skybox")) {
                for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject("skybox").entrySet()) {
                    float value = entry.getValue().getAsFloat();
                    if (!SKYBOXES.contains(entry.getKey()) || !Float.isFinite(value)) {
                        throw new IllegalArgumentException("skybox takes none, overworld and end, and a number for each");
                    }
                    skyboxes.put(entry.getKey(), value);
                }
            }
            String function = json.has("function") ? json.get("function").getAsString() : null;
            if (function != null && !NAME.matcher(function).matches()) {
                throw new IllegalArgumentException("function is not a name");
            }
            if (function != null && signal == null && skyboxes.isEmpty()) {
                throw new IllegalArgumentException("a function needs a signal or a skybox to say when it shows");
            }
            if (function != null != json.has("shader")) {
                throw new IllegalArgumentException("shader and function go together");
            }
            int pixels = json.has("pixels") ? json.get("pixels").getAsInt() : function != null ? 512 : 0;
            if (pixels != 0 && (pixels < 16 || pixels > 1024)) {
                throw new IllegalArgumentException("pixels must be 16 to 1024");
            }
            List<Light> lights = new ArrayList<>();
            JsonArray list = json.getAsJsonArray("lights");
            for (JsonElement element : list == null ? new JsonArray() : list) {
                lights.add(light(element.getAsJsonObject()));
            }
            return new Definition(signal, Map.copyOf(skyboxes), function == null ? null : json.get("shader").getAsString(),
                function, pixels, json.has("smooth") ? json.get("smooth").getAsBoolean() : function == null,
                !json.has("automatic") || json.get("automatic").getAsBoolean(), List.copyOf(lights));
        }

        private static Signal signal(JsonObject json) {
            String fog = json.get("fog").getAsString();
            if (!fog.equals("clouds_end") && !fog.equals("sky_end")) {
                throw new IllegalArgumentException("signal.fog must be clouds_end or sky_end");
            }
            Signal signal = new Signal(fog.equals("clouds_end"), number(json, "min", Float.NaN), number(json, "max", Float.NaN),
                number(json, "apart", 0.01f));
            if (!(signal.min < signal.max) || !(signal.apart >= 0.0f)) {
                throw new IllegalArgumentException("signal.min must be under signal.max");
            }
            return signal;
        }

        private static Light light(JsonObject json) {
            List<Key> keys = new ArrayList<>();
            float last = -1.0f;
            for (JsonElement element : json.getAsJsonArray("keys")) {
                JsonObject key = element.getAsJsonObject();
                float at = number(key, "at", 0.0f);
                float share = number(key, "share", 0.7f);
                JsonArray way = key.getAsJsonArray("direction");
                Vector3f direction = way == null ? new Vector3f(0.0f, 1.0f, 0.0f)
                    : new Vector3f(way.get(0).getAsFloat(), way.get(1).getAsFloat(), way.get(2).getAsFloat());
                if (!(at >= 0.0f && at <= 1.0f && at > last) || !(share >= 0.0f && share <= 1.0f)
                    || !(direction.lengthSquared() > 1.0e-6f) || !direction.isFinite()) {
                    throw new IllegalArgumentException("a key's at, share or direction is out of range");
                }
                last = at;
                keys.add(new Key(at, direction.normalize(), share,
                    key.has("color") ? color(key.get("color").getAsString()) : null));
            }
            float from = number(json, "from", Float.NaN);
            float to = number(json, "to", Float.NaN);
            if (keys.isEmpty() || !(from <= to)) {
                throw new IllegalArgumentException("a light needs from, to and at least one key");
            }
            return new Light(from, to, List.copyOf(keys));
        }

        private static Vector3f color(String hex) {
            if (!hex.matches("#[0-9a-fA-F]{6}")) {
                throw new IllegalArgumentException("a colour is written #rrggbb");
            }
            int rgb = Integer.parseInt(hex.substring(1), 16);
            return new Vector3f((rgb >> 16 & 255) / 255.0f, (rgb >> 8 & 255) / 255.0f, (rgb & 255) / 255.0f);
        }

        private static float number(JsonObject json, String name, float otherwise) {
            return json.has(name) ? json.get(name).getAsFloat() : otherwise;
        }

        /** Which of the lights a signal is in, or -1: a little past the end still counts, as lightning goes there. */
        int lightAt(float signal) {
            int found = -1;
            for (int i = 0; i < this.lights.size(); i++) {
                if (signal >= this.lights.get(i).from - 0.005f) {
                    found = found < 0 || this.lights.get(i).from >= this.lights.get(found).from ? i : found;
                }
            }
            return found;
        }
    }

    /** How many numbers a {@link Frame} puts in the sky uniform (SkyUBO.packSky to packSkyShade). */
    static final int VALUES = 12;

    /** What the frame's uniforms take from the sky (SkyUBO.packSky and the two after it), and where its light is. */
    record Frame(float[] values, Vector3f direction) {
    }

    private static Definition definition;
    /** The source of the definition's function and all it includes, or null. */
    private static String functions;
    /** That source does not compile. */
    private static boolean broken;
    /** What the renderer has a shader for already. */
    private static boolean pictureReady;
    private static boolean functionReady;
    private static boolean functionSent;
    private static String from;
    private static boolean sent;
    private static int pixels;
    /** What the faces were filled from last. */
    private static int drawnWith = NOTHING;
    private static int texture;
    /** Development: the fog distances a server would send, for its pack's skies without the server (packsky=). */
    private static volatile float devSkyEnd;
    private static volatile float devCloudEnd;

    private PackSky() {
    }

    public static void setDevSignal(float skyEnd, float cloudEnd) {
        devSkyEnd = skyEnd;
        devCloudEnd = cloudEnd;
    }

    /** Reads the packs' definition again; the pack on top decides. */
    static void reload(ResourceManager resources) {
        Definition found = null;
        String text = null;
        String origin = null;
        for (Map.Entry<Identifier, Resource> file
            : resources.listResources(FOLDER, id -> id.getPath().endsWith(".json")).entrySet()) {
            try (Reader reader = file.getValue().openAsReader()) {
                Definition read = Definition.parse(JsonParser.parseReader(reader).getAsJsonObject());
                text = read.function == null ? null : flatten(resources, read.shader);
                found = read;
                origin = file.getKey() + " of " + file.getValue().sourcePackId();
                break;
            } catch (IOException | RuntimeException e) {
                RadianteRenderer.LOGGER.warn("The sky {} of {} is left out, and the game's own stays: {}", file.getKey(),
                    file.getValue().sourcePackId(), e.getMessage());
            }
        }
        if (found != null && found.equals(definition) && java.util.Objects.equals(text, functions)) {
            return; // another pack changed: what is compiled still stands
        }
        definition = found;
        functions = text;
        from = origin;
        sent = false;
        broken = false;
    }

    /** A shader include with all it includes put in its place, each file once, as the game puts them together. */
    static String flatten(ResourceManager resources, String shader) throws IOException {
        StringBuilder out = new StringBuilder();
        include(name -> {
            Identifier id = Identifier.parse(name);
            Resource resource = resources.getResource(
                Identifier.fromNamespaceAndPath(id.getNamespace(), "shaders/include/" + id.getPath())).orElse(null);
            if (resource == null) {
                throw new IOException("there is no shader include " + name);
            }
            return VersionCompat.text(resource);
        }, shader, out, new HashSet<>());
        return out.toString();
    }

    interface Includes {
        String read(String name) throws IOException;
    }

    static void include(Includes includes, String name, StringBuilder out, Set<String> seen) throws IOException {
        String full = name.contains(":") ? name : "minecraft:" + name;
        if (!seen.add(full)) {
            return;
        }
        if (seen.size() > MOST_INCLUDES) {
            throw new IOException("more than " + MOST_INCLUDES + " includes");
        }
        for (String line : includes.read(full).split("\\R", -1)) {
            Matcher include = INCLUDE.matcher(line);
            if (include.matches()) {
                include(includes, include.group(1), out, seen);
            } else if (!DROPPED.matcher(line).matches()) {
                out.append(line).append('\n');
            }
        }
    }

    /**
     * The compute shader that fills the six faces (pack_sky.cpp), with the pack's function or from Minecraft's picture, whose
     * faces are as a camera sees them and from the bottom up. {@code function} null: there is only the picture.
     */
    static String wrap(String function, String functions) {
        return """
            #version 460
            layout(local_size_x = 8, local_size_y = 8) in;
            layout(set = 0, binding = 0, rgba16f) uniform image2D radianteFaces;
            layout(set = 0, binding = 1, rgba8) uniform readonly image2D radiantePicture;
            layout(push_constant) uniform RadianteSky {
                vec4 fog;
                float signal;
                float seconds;
                int pixels;
                int work;
            } radianteSky;
            #line 1
            %s
            #line 1
            vec3 radianteDirection(ivec2 face, vec2 at) {
                vec2 c = at * 2.0 - 1.0;
                switch (face.x + 3 * face.y) {
                    case 0: return normalize(vec3(1.0, -c.y, -c.x));
                    case 1: return normalize(vec3(-1.0, -c.y, c.x));
                    case 2: return normalize(vec3(c.x, 1.0, c.y));
                    case 3: return normalize(vec3(c.x, -1.0, -c.y));
                    case 4: return normalize(vec3(c.x, -c.y, 1.0));
                    default: return normalize(vec3(-c.x, -c.y, -1.0));
                }
            }
            vec3 radianteLinear(vec3 c) {
                c = clamp(c, 0.0, 1.0);
                return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
            }
            void main() {
                int pixels = radianteSky.pixels;
                if (radianteSky.work == 1) {
                    if (gl_LocalInvocationIndex != 0u) { return; }
                    // The mean colour of what is over the horizon, by how much of the sky each look stands for.
                    vec4 sum = vec4(0.0);
                    for (int i = 0; i < 6 * 256; i++) {
                        ivec2 face = ivec2(i / 256 %% 3, i / 768);
                        vec2 at = (vec2(i & 15, i >> 4 & 15) + 0.5) / 16.0;
                        vec3 way = radianteDirection(face, at);
                        vec2 c = at * 2.0 - 1.0;
                        float weight = way.y <= 0.0 ? 0.0 : pow(1.0 + dot(c, c), -1.5);
                        sum += weight * vec4(imageLoad(radianteFaces, face * pixels + ivec2(at * float(pixels))).rgb, 1.0);
                    }
                    imageStore(radianteFaces, ivec2(0, 2 * pixels), vec4(sum.rgb / max(sum.a, 1e-6), 1.0));
                    return;
                }
                ivec2 texel = ivec2(gl_GlobalInvocationID.xy);
                ivec2 face = texel / pixels;
                if (face.x > 2 || face.y > 1) { return; }
                ivec2 inFace = texel - face * pixels;
                if (radianteSky.work == 2) {
                    vec3 seen = imageLoad(radiantePicture, face * pixels + pixels - 1 - inFace).rgb;
                    imageStore(radianteFaces, texel, vec4(radianteLinear(seen), 1.0));
                    return;
                }
                vec3 way = radianteDirection(face, (vec2(inFace) + 0.5) / float(pixels));
                vec3 color = %s;
                if (any(isnan(color)) || any(isinf(color))) { color = radianteSky.fog.rgb; }
                imageStore(radianteFaces, texel, vec4(radianteLinear(color), 1.0));
            }
            """.formatted(functions == null ? "" : functions, function == null ? "radianteSky.fog.rgb"
                : function + "(radianteSky.signal, way, radianteSky.seconds, radianteSky.fog.rgb)");
    }

    /**
     * The sky of this frame, or null for Radiante's own: no pack has another, it does not show here, or it is not compiled yet.
     * {@code edge}: how far away the world loaded ends. {@code seconds}: as the packs have them, GameTime times 1200. The
     * light's colour and strength, and the light there is even in the shade, are the environment attributes' at the camera.
     */
    static Frame frame(Minecraft minecraft, LevelRenderState level, float edge, float seconds) {
        var camera = level.cameraRenderState;
        // Lava, powder snow and blindness, in which the game draws no sky.
        boolean hidden = camera.fogType == FogType.LAVA || camera.fogType == FogType.POWDER_SNOW
            || camera.entityRenderState.doesMobEffectBlockSky;
        FogData fog = camera.fogData;
        if (devSkyEnd > 0.0f) {
            fog.skyEnd = devSkyEnd;
            fog.cloudEnd = devCloudEnd;
            VersionCompat.darkBelow(level);
        }
        float signal = definition == null || !Options.packSkies ? Float.NaN
            : definition.now(fog.skyEnd, fog.cloudEnd, level.skyRenderState.skybox.getSerializedName(), hidden);
        boolean named = !Float.isNaN(signal);
        if (named || sent) {
            compile();
        }
        // The function takes seconds to compile the first time; until it is there, the picture is.
        int work = named && functionReady ? FUNCTION : NOTHING;
        if (work == FUNCTION) {
            SkyCapture.forget(); // what it saw last is long past when its picture is next asked for
        } else {
            boolean anywhere = definition == null || definition.automatic;
            if (!Options.packSkies || hidden || !named && !anywhere) {
                SkyCapture.forget();
            } else {
                SkyCapture.update(minecraft, level, pixels(), named);
                if ((named || SkyCapture.differs()) && SkyCapture.hasPicture()) {
                    compile();
                    work = pictureReady ? PICTURE : NOTHING;
                }
            }
        }
        if (work == NOTHING && !sent) {
            return null; // nothing to draw yet, and nothing drawn before to take away
        }
        boolean hand = work == PICTURE && (SkyCapture.isFresh() || drawnWith != PICTURE);
        drawnWith = work;
        TextureProxy.packSkyFrame(work, named ? signal : 0.0f, seconds, fog.color.x, fog.color.y, fog.color.z,
            hand ? SkyCapture.image() : 0L);
        if (work == NOTHING) {
            return null;
        }
        // Where a file with a signal has none, its lights are for other skies than this one.
        boolean itsOwn = definition != null && (named || definition.signal == null && definition.skyboxes.isEmpty());
        int which = itsOwn ? definition.lightAt(named ? signal : 0.0f) : -1;
        Key light;
        if (which >= 0) {
            light = definition.lights.get(which).at(named ? signal : 0.0f);
        } else if (work == PICTURE) {
            SkyPicture.Light found = SkyCapture.light();
            light = new Key(0.0f, found.direction(), found.share(), null);
            which = UNNAMED + SkyCapture.skies() % UNNAMED;
        } else {
            light = new Key(0.0f, new Vector3f(0.0f, 1.0f, 0.0f), 0.0f, null);
        }
        float partialTick = VersionCompat.worldPartialTicks(level);
        var attributes = minecraft.gameRenderer.mainCamera().attributeProbe();
        return frame(light, which, edge, VersionCompat.skyLightColor(minecraft, partialTick),
            attributes.getValue(EnvironmentAttributes.SKY_LIGHT_FACTOR, partialTick),
            VersionCompat.ambientLightColor(minecraft, partialTick));
    }

    /** Texels along a face: the pack's own number, for a sky drawn in cells is only then exact. */
    private static int pixels() {
        return definition != null && definition.pixels > 0 ? definition.pixels
            : AndroidSupport.isAndroid() ? PHONE_PICTURE_PIXELS : PICTURE_PIXELS;
    }

    private static Frame frame(Key light, int which, float edge, Vector3fc skyLight, float skyLightFactor, Vector3fc ambient) {
        // The game multiplies colours as they are written; light adds up in linear.
        float strength = linear(Math.clamp(skyLightFactor, 0.0f, 1.0f));
        Vector3fc tint = light.color == null ? skyLight : light.color;
        float[] rgb = {linear(tint.x()) * strength, linear(tint.y()) * strength, linear(tint.z()) * strength};
        // How bright white is under it in the game, light and shade together: what the eye is held to.
        float white = linear(Math.clamp(0.2126f * skyLight.x() + 0.7152f * skyLight.y() + 0.0722f * skyLight.z(), 0.0f, 1.0f)
            * Math.clamp(skyLightFactor, 0.0f, 1.0f) + 0.2126f * ambient.x() + 0.7152f * ambient.y() + 0.0722f * ambient.z());
        float dark = Math.clamp((float) Math.sqrt(white), 0.25f, 1.0f);
        return new Frame(new float[] {
            texture, pixels, which + 1, dark,
            rgb[0], rgb[1], rgb[2], light.share,
            linear(ambient.x()), linear(ambient.y()), linear(ambient.z()), definition == null || definition.smooth ? edge : -edge,
        }, new Vector3f(light.direction));
    }

    static float linear(float value) {
        return value <= 0.04045f ? Math.max(value, 0.0f) / 12.92f : (float) Math.pow((value + 0.055) / 1.055, 2.4);
    }

    /**
     * Hands the shader over to be compiled, first the one that only knows the picture, which takes no time, and then the one
     * with the pack's function, which may take many seconds; meanwhile the first goes on drawing. Says once how each went.
     */
    private static void compile() {
        if (!sent) {
            sent = true;
            pictureReady = false;
            functionReady = false;
            functionSent = false;
            drawnWith = NOTHING;
            pixels = pixels();
            if (texture == 0) {
                texture = TextureProxy.generateTextureId();
            }
            TextureProxy.prepareImage(texture, 1, pixels * 3, pixels * 2 + 1, VK_FORMAT_R16G16B16A16_SFLOAT);
            TextureProxy.setPackSky(wrap(null, null), texture, pixels);
            return;
        }
        if (functionSent ? functionReady || broken : pictureReady && functions == null) {
            if (TextureProxy.packSkyState() == 0) {
                sent = false; // the renderer was started again since
            }
            return;
        }
        int state = TextureProxy.packSkyState();
        if (state == 0) {
            sent = false;
        } else if (state == 2 && !functionSent) {
            pictureReady = true;
            if (functions == null) {
                RadianteRenderer.LOGGER.info("Sky drawn by a resource pack{}, as Minecraft shows it",
                    definition == null ? "" : ": " + from);
            } else {
                functionSent = true;
                TextureProxy.setPackSky(wrap(definition.function, functions), texture, pixels);
            }
        } else if (state == 2) {
            functionReady = true;
            RadianteRenderer.LOGGER.info("Sky drawn by a resource pack: {}, function {}", from, definition.function);
        } else if (state == 3) {
            broken = true;
            functionSent = true;
            RadianteRenderer.LOGGER.warn("The sky {} does not compile, and is taken as Minecraft shows it: {}", from,
                TextureProxy.packSkyError());
        }
    }
}
