package com.g2806.radiante.client.pipeline;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What a shader pack says about itself besides its name: who made it, what it is based on, where it lives and what it
 * was made for. Every field is optional, and one that is written wrong is left out with a warning for the author
 * ({@code /radiante pack validate}): a pack never fails to load over its card. No game classes here, so it is unit
 * tested ({@code ShaderPackInfoTest}).
 *
 * <p>A pack is a stranger's file: texts are cut to a length and cleaned of control and formatting characters, and a
 * link is only taken when it is a plain {@code https} address.
 */
public record ShaderPackInfo(List<Author> authors, String credits, List<Link> links, String madeFor,
                             List<String> warnings) {

    public static final ShaderPackInfo NONE = new ShaderPackInfo(List.of(), null, List.of(), null, List.of());

    /** The links with a name in every language, in the order they are shown; any other key is its own name. */
    public static final List<String> KNOWN_LINKS =
        List.of("homepage", "discord", "source", "issues", "wiki", "donate");

    private static final int MOST_AUTHORS = 20;
    private static final int MOST_LINKS = 8;
    private static final int LONGEST_NAME = 40;
    private static final int LONGEST_TEXT = 400;
    private static final int LONGEST_ADDRESS = 300;

    /** Someone who made the pack, and what they did in it (null when not said). */
    public record Author(String name, String role) {
    }

    /** {@code kind} is one of {@link #KNOWN_LINKS}, or the pack's own name for the link. */
    public record Link(String kind, URI address) {
        public boolean known() {
            return KNOWN_LINKS.contains(this.kind);
        }
    }

    /** The authors' names on one line, or null without any. */
    public String authorNames() {
        return this.authors.isEmpty() ? null
            : String.join(", ", this.authors.stream().map(Author::name).toList());
    }

    public static ShaderPackInfo parse(JsonObject manifest) {
        if (manifest == null) {
            return NONE;
        }
        List<String> warnings = new ArrayList<>();
        return new ShaderPackInfo(authors(manifest, warnings), text(manifest, "credits", LONGEST_TEXT, warnings),
            links(manifest, warnings), madeFor(manifest), List.copyOf(warnings));
    }

    private static List<Author> authors(JsonObject manifest, List<String> warnings) {
        List<Author> authors = new ArrayList<>();
        JsonElement list = manifest.get("authors");
        if (list != null && !list.isJsonNull()) {
            if (!list.isJsonArray()) {
                warnings.add("\"authors\" is not a list");
            } else {
                for (JsonElement entry : list.getAsJsonArray()) {
                    String name = null;
                    String role = null;
                    if (entry.isJsonPrimitive()) {
                        name = clean(entry.getAsString(), LONGEST_NAME);
                    } else if (entry.isJsonObject()) {
                        name = text(entry.getAsJsonObject(), "name", LONGEST_NAME, warnings);
                        role = text(entry.getAsJsonObject(), "role", LONGEST_NAME, warnings);
                    }
                    if (name == null) {
                        warnings.add("\"authors\" has an entry without a name");
                    } else if (authors.size() < MOST_AUTHORS) {
                        authors.add(new Author(name, role));
                    }
                }
            }
        }
        if (authors.isEmpty()) {
            String author = text(manifest, "author", LONGEST_TEXT, warnings);
            if (author != null) {
                authors.add(new Author(author, null));
            }
        }
        return List.copyOf(authors);
    }

    private static List<Link> links(JsonObject manifest, List<String> warnings) {
        Map<String, URI> found = new LinkedHashMap<>();
        // The first draft of the manifest had it beside the name.
        if (manifest.has("homepage")) {
            addLink(found, "homepage", manifest.get("homepage"), warnings);
        }
        JsonElement links = manifest.get("links");
        if (links != null && !links.isJsonNull()) {
            if (!links.isJsonObject()) {
                warnings.add("\"links\" is not an object of names and addresses");
            } else {
                links.getAsJsonObject().entrySet()
                    .forEach(entry -> addLink(found, entry.getKey(), entry.getValue(), warnings));
            }
        }
        List<Link> list = new ArrayList<>();
        for (String kind : KNOWN_LINKS) {
            URI address = found.remove(kind);
            if (address != null) {
                list.add(new Link(kind, address));
            }
        }
        found.forEach((kind, address) -> list.add(new Link(kind, address)));
        if (list.size() > MOST_LINKS) {
            warnings.add("\"links\" has more than " + MOST_LINKS + "; the last ones are not shown");
        }
        return List.copyOf(list.subList(0, Math.min(MOST_LINKS, list.size())));
    }

    private static void addLink(Map<String, URI> links, String key, JsonElement value, List<String> warnings) {
        String kind = clean(key, 24);
        URI address = value != null && value.isJsonPrimitive() ? address(value.getAsString()) : null;
        if (kind == null || address == null) {
            warnings.add("the link \"" + key + "\" is not an https address");
            return;
        }
        String known = kind.toLowerCase(Locale.ROOT);
        links.put(KNOWN_LINKS.contains(known) ? known : kind, address);
    }

    /**
     * An address a player may be sent to, or null: {@code https} with a host, without a user name before it (which
     * makes "https://discord.gg@elsewhere.com" read as another site) and in plain ASCII, so that no letter only looks
     * like the one of a site they know.
     */
    public static URI address(String text) {
        if (text == null || text.length() > LONGEST_ADDRESS || !text.chars().allMatch(c -> c > 32 && c < 127)) {
            return null;
        }
        try {
            URI address = new URI(text);
            return "https".equalsIgnoreCase(address.getScheme()) && address.getHost() != null
                && address.getUserInfo() == null ? address : null;
        } catch (URISyntaxException notAnAddress) {
            return null;
        }
    }

    /** "Radiante 1.2+ · radiante/v1", from what the manifest requires; null when it says nothing. */
    private static String madeFor(JsonObject manifest) {
        List<String> parts = new ArrayList<>();
        JsonElement requires = manifest.get("requires");
        if (requires != null && requires.isJsonObject() && requires.getAsJsonObject().has("radiante")) {
            JsonElement radiante = requires.getAsJsonObject().get("radiante");
            String wanted = radiante.isJsonPrimitive() ? clean(radiante.getAsString(), 20) : null;
            if (wanted != null) {
                if (wanted.startsWith(">=")) {
                    wanted = wanted.substring(2).trim() + "+";
                } else if (Character.isDigit(wanted.charAt(0))) {
                    wanted += "+";
                }
                parts.add("Radiante " + wanted);
            }
        }
        JsonElement api = manifest.get("api_version");
        if (api != null && api.isJsonPrimitive() && api.getAsString().matches("[1-9]\\d?")) {
            parts.add("radiante/v" + api.getAsString());
        }
        return parts.isEmpty() ? null : String.join("  ·  ", parts);
    }

    private static String text(JsonObject object, String key, int longest, List<String> warnings) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) {
            return null;
        }
        if (!value.isJsonPrimitive()) {
            warnings.add("\"" + key + "\" is not a text");
            return null;
        }
        return clean(value.getAsString(), longest);
    }

    /** A text without control and formatting characters, cut to a length; null when nothing is left. */
    static String clean(String text, int longest) {
        String cleaned = text.replaceAll("[\\p{Cntrl}\\p{Cf}§]", " ").strip();
        return cleaned.isEmpty() ? null : cleaned.length() > longest ? cleaned.substring(0, longest - 1) + "…" : cleaned;
    }
}
