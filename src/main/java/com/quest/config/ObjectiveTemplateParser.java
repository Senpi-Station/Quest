package com.quest.config;

import com.quest.objective.ObjectiveType;
import com.quest.quest.QuestObjectiveTemplate;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Parses the {@code objectives:} list shared by quests.yml and chains.yml.
 *
 * <pre>
 * - type: MINE_BLOCK
 *   targets: [COAL_ORE, DEEPSLATE_COAL_ORE]
 *   amount: 32            # exact, or {min: 16, max: 32}
 *   name: "Mine coal"     # optional display override
 * </pre>
 */
public final class ObjectiveTemplateParser {

    private static final int MAX_TARGETS = 32;

    private ObjectiveTemplateParser() {
    }

    public static QuestObjectiveTemplate parse(Map<?, ?> map, String context) {
        if (map == null) {
            throw new ConfigException(context + ": objective must be a mapping");
        }
        String typeRaw = string(map, "type", context);
        ObjectiveType type;
        try {
            type = ObjectiveType.valueOf(typeRaw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ConfigException(context + ": unknown objective type '" + typeRaw + "'");
        }

        List<String> targets = targets(map.get("targets"), context);
        validateTargets(type, targets, context);

        int min;
        int max;
        Object amount = map.get("amount");
        if (amount instanceof Number number) {
            min = number.intValue();
            max = min;
        } else if (amount instanceof Map<?, ?> amountMap) {
            min = integer(amountMap.get("min"), context + ".amount.min");
            max = integer(amountMap.get("max"), context + ".amount.max");
        } else {
            throw new ConfigException(context + ": amount must be a number or {min, max}");
        }
        if (min < 1) {
            throw new ConfigException(context + ": amount must be >= 1 (got " + min + ")");
        }
        if (max < min) {
            throw new ConfigException(context + ": amount.max must be >= amount.min");
        }
        if (max > 1_000_000) {
            throw new ConfigException(context + ": amount.max is unreasonably large (" + max + ")");
        }

        String name = map.get("name") == null ? null : map.get("name").toString();
        String world = map.get("world") == null ? null : map.get("world").toString();
        return new QuestObjectiveTemplate(type, targets, min, max, name, world);
    }

    private static List<String> targets(Object raw, String context) {
        List<String> targets = new ArrayList<>();
        if (raw == null) {
            return targets;
        }
        if (raw instanceof Iterable<?> iterable) {
            for (Object element : iterable) {
                if (element != null && !element.toString().isBlank()) {
                    targets.add(element.toString().trim().toUpperCase(Locale.ROOT));
                }
            }
        } else {
            for (String part : raw.toString().split(",")) {
                if (!part.isBlank()) {
                    targets.add(part.trim().toUpperCase(Locale.ROOT));
                }
            }
        }
        if (targets.size() > MAX_TARGETS) {
            throw new ConfigException(context + ": at most " + MAX_TARGETS + " targets are allowed");
        }
        return targets;
    }

    private static void validateTargets(ObjectiveType type, List<String> targets, String context) {
        if (targets.isEmpty() && !type.allowsEmptyTargets()) {
            throw new ConfigException(context + ": objective " + type + " needs at least one target");
        }
        for (String target : targets) {
            switch (type.targetKind()) {
                case MATERIAL -> {
                    if (!com.quest.objective.TargetGroups.isMaterialGroup(target)
                            && Material.matchMaterial(target) == null) {
                        throw new ConfigException(context + ": unknown material or group '" + target + "'");
                    }
                }
                case ENTITY -> {
                    if (!com.quest.objective.TargetGroups.isEntityGroup(target) && !isEntity(target)) {
                        throw new ConfigException(context + ": unknown entity type or group '" + target + "'");
                    }
                }
                case BIOME -> {
                    if (!isBiome(target)) {
                        throw new ConfigException(context + ": unknown biome '" + target + "'");
                    }
                }
                case WORLD -> {
                    // Worlds may load later; the listener compares at runtime.
                }
                case LOCATION -> {
                    String[] parts = target.split(",");
                    if (parts.length != 5 || parts[0].isBlank()) {
                        throw new ConfigException(context + ": location target '" + target
                                + "' must look like world,x,y,z,radius");
                    }
                    try {
                        Double.parseDouble(parts[1]);
                        Double.parseDouble(parts[2]);
                        Double.parseDouble(parts[3]);
                        double radius = Double.parseDouble(parts[4]);
                        if (radius <= 0) {
                            throw new NumberFormatException("radius must be positive");
                        }
                    } catch (NumberFormatException exception) {
                        throw new ConfigException(context + ": location target '" + target
                                + "' has invalid coordinates or radius (" + exception.getMessage() + ")");
                    }
                }
                case NONE -> throw new ConfigException(context + ": objective " + type + " takes no targets");
            }
        }
    }

    private static boolean isEntity(String target) {
        try {
            EntityType.valueOf(target);
            return true;
        } catch (IllegalArgumentException ignored) {
            NamespacedKey key = NamespacedKey.fromString(target.toLowerCase(Locale.ROOT));
            return key != null && Registry.ENTITY_TYPE.get(key) != null;
        }
    }

    private static boolean isBiome(String target) {
        NamespacedKey key = NamespacedKey.fromString(target.toLowerCase(Locale.ROOT));
        return key != null && Registry.BIOME.get(key) != null;
    }

    private static String string(Map<?, ?> map, String key, String context) {
        Object value = map.get(key);
        if (value == null) {
            throw new ConfigException(context + ": missing '" + key + "'");
        }
        return value.toString();
    }

    private static int integer(Object value, String context) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        throw new ConfigException(context + " must be a number");
    }
}
