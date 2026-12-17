package com.quest.objective;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.entity.Animals;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;

import java.util.HashSet;
import java.util.Set;

/**
 * Pseudo-target aliases usable in quests.yml besides concrete materials/entities,
 * plus the event-side keys they expand to.
 */
public final class TargetGroups {

    public static final String MONSTER = "MONSTER";
    public static final String ANIMAL = "ANIMAL";
    public static final String ORES = "ORES";
    public static final String LOGS = "LOGS";
    public static final String LEAVES = "LEAVES";

    private static final Set<String> MATERIAL_GROUPS = Set.of(ORES, LOGS, LEAVES);
    private static final Set<String> ENTITY_GROUPS = Set.of(MONSTER, ANIMAL);

    private TargetGroups() {
    }

    public static boolean isMaterialGroup(String target) {
        return target != null && MATERIAL_GROUPS.contains(target.toUpperCase(java.util.Locale.ROOT));
    }

    public static boolean isEntityGroup(String target) {
        return target != null && ENTITY_GROUPS.contains(target.toUpperCase(java.util.Locale.ROOT));
    }

    /** Extra keys a broken block material matches, besides its own name. */
    public static Set<String> materialKeys(Material material) {
        Set<String> keys = new HashSet<>();
        String name = material.name();
        if (name.endsWith("_ORE")) {
            keys.add(ORES);
        }
        if (Tag.LOGS.isTagged(material)) {
            keys.add(LOGS);
        }
        if (Tag.LEAVES.isTagged(material)) {
            keys.add(LEAVES);
        }
        return keys;
    }

    /** Extra keys a killed entity matches, besides its entity type name. */
    public static Set<String> entityKeys(LivingEntity entity) {
        Set<String> keys = new HashSet<>();
        if (entity instanceof Monster) {
            keys.add(MONSTER);
        }
        if (entity instanceof Animals) {
            keys.add(ANIMAL);
        }
        return keys;
    }
}
