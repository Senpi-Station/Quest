package com.quest.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Adventure text helpers: legacy '&' colour codes and {placeholder} replacement. */
public final class MessageUtil {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private MessageUtil() {
    }

    public static Component parse(String raw) {
        return LEGACY.deserialize(raw == null ? "" : raw);
    }

    public static List<Component> parseAll(List<String> raw) {
        List<Component> components = new ArrayList<>();
        if (raw != null) {
            for (String line : raw) {
                components.add(parse(line));
            }
        }
        return components;
    }

    public static String replace(String template, Map<String, String> placeholders) {
        if (template == null) {
            return "";
        }
        String out = template;
        if (placeholders != null) {
            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                out = out.replace("{" + entry.getKey() + "}", entry.getValue() == null ? "" : entry.getValue());
            }
        }
        return out;
    }

    /** Pairwise helper: placeholders("player", name, "amount", "500"). */
    public static Map<String, String> placeholders(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    public static Map<String, String> merge(Map<String, String> base, String... pairs) {
        Map<String, String> map = new LinkedHashMap<>(base);
        map.putAll(placeholders(pairs));
        return map;
    }
}
