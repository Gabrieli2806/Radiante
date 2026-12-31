package com.g2806.radiante.client.option;

import com.g2806.radiante.client.pipeline.Pipeline;
import com.g2806.radiante.client.pipeline.PipelineBuild;
import com.g2806.radiante.client.pipeline.PipelineSettings;
import com.g2806.radiante.client.pipeline.RtAttributes;
import com.g2806.radiante.client.render.BlockEmissionControls;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * The look of the game as one line of text, to hand to someone else: the shader pack's settings, tone mapping, the
 * night sky and the lighting options. What depends on the machine is left out - the upscaler and its mode, frame
 * generation, HDR, render distance, chunk building - so a code from a strong GPU does not slow down a weak one. The ray
 * tracer goes with the look, as the two do not draw everything alike; one the GPU cannot run is not used there.
 *
 * <p>A code is text from a stranger. Importing one only ever sets settings that exist here, to values their own type
 * allows; anything else in it is skipped.
 */
public final class SettingsCode {

    private static final String PREFIX = "RADIANTE1:";
    /** Longer than any real code by far; keeps a pasted novel from being unpacked. */
    private static final int MAX_CODE_LENGTH = 32 * 1024;
    private static final int MAX_UNPACKED_LENGTH = 256 * 1024;
    private static final int MAX_PACK_NAME = 60;

    /** The modules a code carries, by the short name used inside it. */
    private static final Map<String, String> MODULES = Map.of(
        "rt", Pipeline.RAY_TRACING_MODULE_NAME,
        "tm", Pipeline.TONE_MAPPING_MODULE_NAME,
        "pr", Pipeline.POST_RENDER_MODULE_NAME);

    /** Options a code carries: on/off ones (null) and numbers with the range their sliders allow. */
    private static final Map<String, int[]> OPTIONS = new LinkedHashMap<>();

    static {
        for (String key : new String[] {"biomeAmbiance", "firstPersonShadow", "heldItemLight", "rainWetness",
            "snowAccumulation", "snowOnPaths",
            Options.OLD_SUN_PATH_KEY, "moonFollowsSun", "vanillaCelestialOrientation", "packSkies", "blockLightSampling", "glowingPixelLight", "unlitBlockLight"}) {
            OPTIONS.put(key, null);
        }
        for (String key : new String[] {"sunPathTilt", "moonPathTilt"}) {
            OPTIONS.put(key, new int[] {-Options.MAX_PATH_TILT, Options.MAX_PATH_TILT});
        }
        for (String key : new String[] {"sunPathAzimuth", "sunSpriteRotation", "moonPathAzimuth",
            "moonSpriteRotation"}) {
            OPTIONS.put(key, new int[] {-Options.MAX_ROTATION, Options.MAX_ROTATION});
        }
        for (String key : new String[] {"volumetricFogStrength", "biomeAmbianceStrength", "starAltitude", "dayBrightness",
            "nightBrightness", "emissionBrightness", "heldLightBrightness"}) {
            OPTIONS.put(key, new int[] {0, 400});
        }
        OPTIONS.put("entityLightReach", new int[] {8, 256});
    }

    private static final Pattern RANGE = Pattern.compile("(-?[0-9.]+)-(-?[0-9.]+)");

    private SettingsCode() {
    }

    /** Settings read from a code and checked, not applied yet. */
    public static final class Parsed {

        private final Map<String, String> options = new LinkedHashMap<>();
        private final Map<String, Map<String, String>> modules = new LinkedHashMap<>();
        private int skipped;
        private String pack;

        /** The name of the shader pack the look was made with; null in a code from before it was written down. */
        public String pack() {
            return this.pack;
        }

        /** How many settings the code sets here. */
        public int count() {
            int count = this.options.size();
            for (Map<String, String> values : this.modules.values()) {
                count += values.size();
            }
            return count;
        }

        /** Settings in the code this version does not have or would not accept. */
        public int skipped() {
            return this.skipped;
        }
    }

    // ---- export ----

    /** The applied settings as a code. */
    public static String export() {
        JsonObject root = new JsonObject();
        // For the one who gets the code to know, never to act on: a pack's own settings only do something with it.
        com.g2806.radiante.client.pipeline.ShaderPackLibrary.Entry pack =
            com.g2806.radiante.client.pipeline.ShaderPackLibrary.entry(
                com.g2806.radiante.client.pipeline.PipelineShaderPack.shaderPackPath());
        if (pack != null) {
            root.addProperty("pack", pack.displayName());
        }
        JsonObject options = new JsonObject();
        Options.exportValues(OPTIONS.keySet()).forEach(options::addProperty);
        options.addProperty("blockEmissionOverrides", EmissionOverrides.serialize(EmissionOverrides.parse(Options.blockEmissionOverrides)));
        root.add("o", options);
        for (Map.Entry<String, String> module : MODULES.entrySet()) {
            String prefix = attributePrefix(module.getValue());
            JsonObject values = new JsonObject();
            for (Map.Entry<String, String> attribute : PipelineSettings.moduleValues(module.getValue()).entrySet()) {
                String name = attribute.getKey();
                String value = attribute.getValue();
                // Only what an import would take back: file paths and other free text stay out of a code, and the
                // renderer's debug views are nobody's look.
                String type = PipelineSettings.getModuleAttributeType(module.getValue(), name);
                if (value == null || !name.startsWith(prefix) || type == null || !allowed(type, value)
                    || notCarried(name)) {
                    continue;
                }
                // Enum values repeat their attribute's name; "~" stands for it.
                values.addProperty(name.substring(prefix.length()),
                    value.startsWith(name + ".") ? "~" + value.substring(name.length() + 1) : value);
            }
            root.add(module.getKey(), values);
        }
        byte[] text = root.toString().getBytes(StandardCharsets.UTF_8);
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true);
        deflater.setInput(text);
        deflater.finish();
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        while (!deflater.finished()) {
            packed.write(buffer, 0, deflater.deflate(buffer));
        }
        deflater.end();
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(packed.toByteArray());
    }

    /** The game's values now of everything a code carries, to compare looks with ({@link #differences}). */
    public static final class Now {
        private final Map<String, String> options = Options.exportValues(OPTIONS.keySet());
        private final Map<String, Map<String, String>> modules = new LinkedHashMap<>();

        public Now() {
            this.options.put("blockEmissionOverrides",
                EmissionOverrides.serialize(EmissionOverrides.parse(Options.blockEmissionOverrides)));
            for (String module : MODULES.values()) {
                this.modules.put(module, PipelineSettings.moduleValues(module));
            }
        }
    }

    /** The settings a look would change, by option or attribute name: none when the game looks like it already. */
    public static java.util.List<String> differences(Parsed parsed, Now now) {
        java.util.List<String> names = new java.util.ArrayList<>();
        parsed.options.forEach((key, value) -> {
            // The old sun path switch is read into the settings that replaced it.
            if (!key.equals(Options.OLD_SUN_PATH_KEY) && !same(value, now.options.get(key))) {
                names.add(key);
            }
        });
        parsed.modules.forEach((module, values) -> values.forEach((name, value) -> {
            if (!same(value, now.modules.get(module).get(name))) {
                names.add(name);
            }
        }));
        return names;
    }

    /** Whether two values are one: as text, or as numbers ("0.5" and "0.50"). */
    static boolean same(String a, String b) {
        if (a == null || a.equals(b)) {
            return true;
        }
        if (b == null) {
            return false;
        }
        try {
            return Double.compare(Double.parseDouble(a), Double.parseDouble(b)) == 0;
        } catch (NumberFormatException text) {
            return false;
        }
    }

    // ---- import ----

    /** Reads and checks a code; null when the text is not one. */
    public static Parsed parse(String code) {
        if (code == null) {
            return null;
        }
        String trimmed = code.trim();
        if (!trimmed.startsWith(PREFIX) || trimmed.length() > MAX_CODE_LENGTH) {
            return null;
        }
        try {
            byte[] packed = Base64.getUrlDecoder().decode(trimmed.substring(PREFIX.length()));
            Inflater inflater = new Inflater(true);
            inflater.setInput(packed);
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            while (!inflater.finished()) {
                int n = inflater.inflate(buffer);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    break;
                }
                text.write(buffer, 0, n);
                if (text.size() > MAX_UNPACKED_LENGTH) {
                    inflater.end();
                    return null;
                }
            }
            inflater.end();
            JsonObject root = JsonParser.parseString(text.toString(StandardCharsets.UTF_8)).getAsJsonObject();
            Parsed parsed = new Parsed();
            String pack = text(root.get("pack"));
            if (pack != null && !pack.isBlank()) {
                String name = pack.replaceAll("[\\p{Cntrl}§]", "").strip();
                parsed.pack = name.length() > MAX_PACK_NAME ? name.substring(0, MAX_PACK_NAME) : name;
            }
            readOptions(root, parsed);
            for (Map.Entry<String, String> module : MODULES.entrySet()) {
                readModule(root, module.getKey(), module.getValue(), parsed);
            }
            return parsed.count() == 0 ? null : parsed;
        } catch (RuntimeException | java.util.zip.DataFormatException notACode) {
            return null;
        }
    }

    private static void readOptions(JsonObject root, Parsed parsed) {
        if (!root.has("o") || !root.get("o").isJsonObject()) {
            return;
        }
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("o").entrySet()) {
            String value = text(entry.getValue());
            if (entry.getKey().equals("blockEmissionOverrides") && value != null) {
                try {
                    if (!JsonParser.parseString(value).isJsonObject()) throw new IllegalArgumentException();
                    parsed.options.put(entry.getKey(), EmissionOverrides.serialize(EmissionOverrides.parse(value)));
                } catch (RuntimeException invalid) {
                    parsed.skipped++;
                }
                continue;
            }
            if (value == null || !OPTIONS.containsKey(entry.getKey())) {
                parsed.skipped++;
                continue;
            }
            int[] range = OPTIONS.get(entry.getKey());
            if (range == null) {
                if (!value.equals("true") && !value.equals("false")) {
                    parsed.skipped++;
                    continue;
                }
            } else {
                try {
                    int number = Integer.parseInt(value);
                    value = String.valueOf(Math.max(range[0], Math.min(range[1], number)));
                } catch (NumberFormatException e) {
                    parsed.skipped++;
                    continue;
                }
            }
            parsed.options.put(entry.getKey(), value);
        }
    }

    private static void readModule(JsonObject root, String shortName, String moduleName, Parsed parsed) {
        if (!root.has(shortName) || !root.get(shortName).isJsonObject()) {
            return;
        }
        String prefix = attributePrefix(moduleName);
        Map<String, String> values = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject(shortName).entrySet()) {
            String name = prefix + entry.getKey();
            String value = text(entry.getValue());
            String type = PipelineSettings.getModuleAttributeType(moduleName, name);
            if (value != null && value.startsWith("~")) {
                value = name + "." + value.substring(1);
            }
            if (value == null || type == null || !allowed(type, value) || notCarried(name)) {
                parsed.skipped++;
                continue;
            }
            values.put(name, value);
        }
        if (!values.isEmpty()) {
            // A code from before there were two ray tracers is a look of the path tracer.
            if (moduleName.equals(Pipeline.RAY_TRACING_MODULE_NAME) && !values.containsKey(RtAttributes.TRACER_ATTRIBUTE)
                && PipelineSettings.getModuleAttributeType(moduleName, RtAttributes.TRACER_ATTRIBUTE) != null) {
                values.put(RtAttributes.TRACER_ATTRIBUTE, "pt");
            }
            parsed.modules.put(moduleName, values);
        }
    }

    /** The renderer's debug views, and what every build sets by itself. */
    private static boolean notCarried(String name) {
        return name.contains("debug") || name.equals(RtAttributes.FLUX_RAW_LIGHT_ATTRIBUTE);
    }

    private static String text(JsonElement element) {
        return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
    }

    /** "render_pipeline.module.x.name" names the module whose attributes start "render_pipeline.module.x.attribute.". */
    private static String attributePrefix(String moduleName) {
        return moduleName.substring(0, moduleName.length() - "name".length()) + "attribute.";
    }

    /** True when {@code value} is one the attribute's declared type allows. */
    public static boolean allowed(String type, String value) {
        if (value.length() > 256) {
            return false;
        }
        try {
            if (type.equals("bool")) {
                return value.equals("render_pipeline.true") || value.equals("render_pipeline.false");
            }
            if (type.startsWith("int_range:") || type.startsWith("float_range:")) {
                Matcher range = RANGE.matcher(type.substring(type.indexOf(':') + 1));
                if (!range.matches()) {
                    return false;
                }
                double number = type.startsWith("int_range:") ? Integer.parseInt(value) : Double.parseDouble(value);
                return Double.isFinite(number) && number >= Double.parseDouble(range.group(1))
                    && number <= Double.parseDouble(range.group(2));
            }
            if (type.startsWith("enum:")) {
                for (String option : type.substring(5).split("-")) {
                    if (option.equals(value)) {
                        return true;
                    }
                }
                return false;
            }
            if (type.equals("vec3")) {
                String[] parts = value.split(",");
                if (parts.length != 3) {
                    return false;
                }
                for (String part : parts) {
                    double number = Double.parseDouble(part.trim());
                    if (!Double.isFinite(number) || Math.abs(number) > 1.0e6) {
                        return false;
                    }
                }
                return true;
            }
        } catch (NumberFormatException e) {
            return false;
        }
        return false;
    }

    /**
     * Applies and saves checked settings; true when the pipeline has to be rebuilt. Values the shader pack reads live
     * are handed to the renderer here instead.
     */
    public static boolean apply(Parsed parsed) {
        com.g2806.radiante.client.render.GpuCrashGuard.leaveSafeMode();
        // The old sun path switch goes first: the path settings, in a code that has them, say more exactly.
        String oldSunPath = parsed.options.get(Options.OLD_SUN_PATH_KEY);
        if (oldSunPath != null) {
            Options.importValue("sunPathTilt", Boolean.parseBoolean(oldSunPath) ? "0"
                : String.valueOf(Options.SUN_PATH_TILTED_DEGREES));
            Options.importValue("sunPathAzimuth", "0");
        }
        String emission = parsed.options.get("blockEmissionOverrides");
        if (emission != null) BlockEmissionControls.apply(EmissionOverrides.parse(emission));
        parsed.options.forEach((key, value) -> {
            if (!key.equals(Options.OLD_SUN_PATH_KEY)) {
                Options.importValue(key, value);
            }
        });
        Options.overwriteConfig();
        boolean changed = false;
        for (Map.Entry<String, Map<String, String>> module : parsed.modules.entrySet()) {
            for (Map.Entry<String, String> attribute : module.getValue().entrySet()) {
                changed |= PipelineSettings.setModuleValue(module.getKey(), attribute.getKey(), attribute.getValue());
            }
        }
        if (!changed) {
            return false;
        }
        boolean rebuild = PipelineBuild.takeStructuralChange() || !PipelineBuild.pushRuntimeChanges();
        Pipeline.savePipeline();
        return rebuild;
    }
}
