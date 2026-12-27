package com.g2806.radiante.client.pipeline;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Locale;

/**
 * The checks of a shader pack's manifest that can be made without loading it: the pack it {@code extends}, the
 * {@code api_version} it is written for, and the Radiante version it {@code requires}. A pack that fails one is
 * listed with the reason and not loaded. No game classes here, so the rules are unit tested
 * ({@code ShaderPackManifestTest}).
 *
 * <p>The base id and major must match the native loader's ({@code shader_pack_extends.hpp}:
 * {@code BUILT_IN_BASE_ID}, {@code BUILT_IN_BASE_MAJOR}), which refuses the same packs when they are loaded anyway.
 */
public final class ShaderPackManifest {

    /** The one pack others can build on today. */
    public static final String BASE_ID = "radiante-pt";
    /** The major version of radiante-pt's pack interface (its hook points): {@code "extends": "radiante-pt@1"}. */
    public static final int BASE_MAJOR = 1;
    /**
     * The newest {@code api_version} this Radiante offers. 0 is "built on Radiante PT's files"; 1 is a pack that
     * uses the versioned {@code radiante/v1} headers, which ship with the mod. A pack declaring 1 was refused as
     * written for a newer Radiante while every example already used those headers under a declared 0.
     */
    public static final int API_VERSION = 1;

    /** The feature a pack with a denoiser of its own asks for. */
    private static final String OWN_DENOISER = "denoiser_signals";
    private static final String FLUX = "flux";

    /**
     * The parts of the pack interface a pack can ask for by name in {@code "requires": {"features": [...]}}, each
     * added to radiante/v1 or radiante-pt@1 after the first release that had shader packs. A pack that names one this
     * Radiante does not know is refused in the list, with the name, instead of failing to compile when chosen: a
     * feature names what the pack needs, where a version number only says when it came, and works across the mod's
     * versions for every Minecraft version alike.
     */
    public static final java.util.Set<String> FEATURES = java.util.Set.of(
        // radiante/v1/noise.glsl.
        "noise",
        // radianteTime() and radianteFrame() in common/pack_world.glsl.
        "clock",
        // radianteHealth(), radianteHurt() and the other values of the player in common/pack_world.glsl.
        "player_state",
        // Textures without a binding, named in shaders by RADIANTE_TEXTURE_<NAME>.
        "named_resources",
        // hookShadowSoftness in hooks/ray_origins.glsl, behind RADIANTE_HOOK_SHADOW_SOFTNESS.
        "shadow_softness",
        // A vec3 attribute shown as three sliders.
        "colour_settings",
        // hooks/glass_frost.glsl, radianteIsGlassFrost.
        "glass_frost",
        // hooks/footprints.glsl.
        "footprints",
        // hooks/falling_weather.glsl, radianteIsSnowfall.
        "falling_weather",
        // hookChangesEveryFrame() for hookSurface.
        "changes_every_frame",
        // hookPlayerShadow and hookHeldLightPosition in hooks/ray_origins.glsl.
        "player_shadows",
        // Written for Radiante Flux too, although it replaces files of Radiante PT's; see writtenForFlux.
        FLUX,
        // The noisy light apart, for a denoiser of the pack's own; see ownDenoiser.
        OWN_DENOISER);

    /**
     * Whether the pack cleans the noise itself: it names {@code denoiser_signals}, as something it needs or as one it
     * can do without ({@code "denoiser_signals?"}). DLSS Ray Reconstruction takes that denoiser's place, so the
     * player is told so, and how to use the pack's.
     */
    public static boolean ownDenoiser(JsonObject manifest) {
        return namesFeature(manifest, OWN_DENOISER);
    }

    /**
     * Whether the pack says it is written for Radiante Flux as well: it names {@code flux} ({@code "flux?"} for a Radiante
     * that does not know the word). Without it a pack that replaces files only Radiante PT reads is drawn by Radiante PT.
     */
    static boolean writtenForFlux(JsonObject manifest) {
        return namesFeature(manifest, FLUX);
    }

    private static boolean namesFeature(JsonObject manifest, String wanted) {
        JsonElement requires = manifest == null ? null : manifest.get("requires");
        JsonElement features = requires == null || !requires.isJsonObject() ? null
            : requires.getAsJsonObject().get("features");
        if (features == null || !features.isJsonArray()) {
            return false;
        }
        for (JsonElement feature : features.getAsJsonArray()) {
            if (feature.isJsonPrimitive()) {
                String name = feature.getAsString().trim().toLowerCase(Locale.ROOT);
                if (name.equals(wanted) || name.equals(wanted + "?")) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Why a pack cannot be used: a translation key and its argument. */
    public record Problem(String key, String detail) {
    }

    private ShaderPackManifest() {
    }

    /** The first problem of a manifest (null when there is none or no manifest), checked in the order above. */
    public static Problem check(JsonObject manifest, String modVersion) {
        if (manifest == null) {
            return null;
        }
        Problem problem = extendsProblem(manifest.get("extends"));
        if (problem == null) {
            problem = apiVersionProblem(manifest.get("api_version"));
        }
        if (problem == null) {
            problem = requiresProblem(manifest.get("requires"), modVersion);
        }
        return problem;
    }

    /** {@code "radiante-pt"} or {@code "radiante-pt@1"}; anything else is a pack Radiante cannot build on. */
    static Problem extendsProblem(JsonElement value) {
        if (value == null || value.isJsonNull()) {
            return null;
        }
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            return new Problem("screen.radiante.shader_packs.problem.base", value.toString());
        }
        String text = value.getAsString().trim();
        int at = text.indexOf('@');
        String id = (at < 0 ? text : text.substring(0, at)).toLowerCase(Locale.ROOT);
        if (!id.equals(BASE_ID)) {
            return new Problem("screen.radiante.shader_packs.problem.base", text);
        }
        if (at >= 0) {
            String major = text.substring(at + 1);
            if (!major.matches("\\d{1,4}")) {
                return new Problem("screen.radiante.shader_packs.problem.base", text);
            }
            if (Integer.parseInt(major) != BASE_MAJOR) {
                return new Problem("screen.radiante.shader_packs.problem.base_version", text);
            }
        }
        return null;
    }

    /** A pack written for a newer interface than this Radiante offers. */
    static Problem apiVersionProblem(JsonElement value) {
        if (value == null || value.isJsonNull() || !value.isJsonPrimitive()) {
            return null;
        }
        int version;
        try {
            version = (int) Math.floor(Double.parseDouble(value.getAsString().trim()));
        } catch (NumberFormatException e) {
            return null; // Shown as written; only a number can be checked.
        }
        return version > API_VERSION
            ? new Problem("screen.radiante.shader_packs.problem.api_version", Integer.toString(version)) : null;
    }

    /**
     * {@code "requires": {"radiante": ">=1.2"}}: the Radiante version the pack needs ({@code >=}, {@code >},
     * {@code =}, {@code <=}, {@code <}, or a bare version meaning {@code >=}). {@code "features"} is checked first, by
     * featuresProblem.
     */
    static Problem requiresProblem(JsonElement value, String modVersion) {
        if (value == null || !value.isJsonObject()) {
            return null;
        }
        Problem missing = featuresProblem(value.getAsJsonObject().get("features"));
        if (missing != null) {
            return missing;
        }
        JsonElement radiante = value.getAsJsonObject().get("radiante");
        if (radiante == null || !radiante.isJsonPrimitive() || modVersion == null || modVersion.isBlank()) {
            return null;
        }
        String wanted = radiante.getAsString().trim();
        String operator = ">=";
        for (String candidate : new String[] {">=", "<=", "==", ">", "<", "="}) {
            if (wanted.startsWith(candidate)) {
                operator = candidate;
                wanted = wanted.substring(candidate.length()).trim();
                break;
            }
        }
        if (!wanted.matches("\\d+(\\.\\d+)*")) {
            return new Problem("screen.radiante.shader_packs.problem.requires", radiante.getAsString());
        }
        int order = compareVersions(modVersion, wanted);
        boolean met = switch (operator) {
            case ">" -> order > 0;
            case "<=" -> order <= 0;
            case "<" -> order < 0;
            case "=", "==" -> order == 0;
            default -> order >= 0;
        };
        return met ? null : new Problem("screen.radiante.shader_packs.problem.requires", radiante.getAsString());
    }

    /** The first feature a pack asks for that this Radiante does not have (FEATURES), or null. */
    static Problem featuresProblem(JsonElement value) {
        if (value == null || !value.isJsonArray()) {
            return null;
        }
        for (JsonElement feature : value.getAsJsonArray()) {
            if (!feature.isJsonPrimitive()) {
                continue;
            }
            String name = feature.getAsString().trim().toLowerCase(Locale.ROOT);
            // "name?": used where this Radiante has it (#ifdef RADIANTE_FEATURE_NAME), and no reason to refuse it.
            if (name.endsWith("?")) {
                continue;
            }
            if (!name.isEmpty() && !FEATURES.contains(name)) {
                return new Problem("screen.radiante.shader_packs.problem.feature", feature.getAsString().trim());
            }
        }
        return null;
    }

    /** Dotted versions compared number by number ("1.10" after "1.9"); "+26.3" or "-beta" suffixes are ignored. */
    static int compareVersions(String a, String b) {
        String[] left = plain(a).split("\\.");
        String[] right = plain(b).split("\\.");
        for (int i = 0; i < Math.max(left.length, right.length); i++) {
            int l = i < left.length ? number(left[i]) : 0;
            int r = i < right.length ? number(right[i]) : 0;
            if (l != r) {
                return Integer.compare(l, r);
            }
        }
        return 0;
    }

    private static String plain(String version) {
        String text = version.trim();
        int cut = text.length();
        for (char separator : new char[] {'+', '-', ' '}) {
            int index = text.indexOf(separator);
            if (index >= 0) {
                cut = Math.min(cut, index);
            }
        }
        return text.substring(0, cut);
    }

    private static int number(String part) {
        try {
            return Integer.parseInt(part);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
