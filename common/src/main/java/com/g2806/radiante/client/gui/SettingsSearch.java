package com.g2806.radiante.client.gui;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * How the settings are searched: capitals and accents do not count ("reconstruccion" finds "Reconstrucción"), and
 * the words may be in any order ("light brightness" finds "Brightness of Light").
 */
final class SettingsSearch {

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    private SettingsSearch() {
    }

    static String fold(String text) {
        return MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
    }

    /** Whether the text has every word of the search, which {@link #fold} was applied to. */
    static boolean matches(String folded, String text) {
        String in = fold(text);
        for (String word : folded.split("\\s+")) {
            if (!in.contains(word)) {
                return false;
            }
        }
        return true;
    }
}
