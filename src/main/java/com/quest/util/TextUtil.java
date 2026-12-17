package com.quest.util;

import java.util.Collection;
import java.util.Locale;
import java.util.StringJoiner;

public final class TextUtil {

    private TextUtil() {
    }

    /** "COAL_ORE" -> "Coal Ore", "minecraft:plains" -> "Plains". */
    public static String humanize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String value = raw;
        int colon = value.indexOf(':');
        if (colon >= 0) {
            value = value.substring(colon + 1);
        }
        String[] parts = value.toLowerCase(Locale.ROOT).split("[_\\-]");
        StringJoiner joiner = new StringJoiner(" ");
        for (String part : parts) {
            if (!part.isEmpty()) {
                joiner.add(Character.toUpperCase(part.charAt(0)) + part.substring(1));
            }
        }
        return joiner.toString();
    }

    /** "Coal Ore, Iron Ore and 2 more" */
    public static String summarize(Collection<String> values, int max) {
        if (values == null || values.isEmpty()) {
            return "";
        }
        StringJoiner joiner = new StringJoiner(", ");
        int shown = 0;
        for (String value : values) {
            if (shown >= max) {
                return joiner + " +" + (values.size() - max) + " more";
            }
            joiner.add(humanize(value));
            shown++;
        }
        return joiner.toString();
    }
}
