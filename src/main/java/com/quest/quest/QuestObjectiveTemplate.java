package com.quest.quest;

import com.quest.objective.ObjectiveType;
import com.quest.util.TextUtil;

import java.util.List;

/**
 * Objective definition inside a quest template: a type, a target group and an
 * amount range that is randomized when the quest is assigned.
 */
public record QuestObjectiveTemplate(
        ObjectiveType type,
        List<String> targets,
        int minAmount,
        int maxAmount,
        String displayName,
        String world) {

    public QuestObjectiveTemplate {
        if (type == null) {
            throw new IllegalArgumentException("objective type must not be null");
        }
        targets = targets == null ? List.of() : List.copyOf(targets);
        if (targets.isEmpty() && !type.allowsEmptyTargets()) {
            throw new IllegalArgumentException("objective " + type + " requires at least one target");
        }
        if (minAmount < 1) {
            throw new IllegalArgumentException("objective amount must be >= 1");
        }
        if (maxAmount < minAmount) {
            throw new IllegalArgumentException("objective maxAmount must be >= minAmount");
        }
        world = world == null || world.isBlank() ? null : world.trim().toUpperCase(java.util.Locale.ROOT);
    }

    public QuestObjectiveTemplate(ObjectiveType type, List<String> targets, int minAmount, int maxAmount) {
        this(type, targets, minAmount, maxAmount, null, null);
    }

    /** Human readable objective line without progress, e.g. "Mine Coal Ore". */
    public String describe() {
        if (displayName != null && !displayName.isBlank()) {
            return displayName;
        }
        String summary = TextUtil.summarize(targets, 2);
        return switch (type) {
            case MINE_BLOCK -> "Mine " + summary;
            case KILL_ENTITY -> "Defeat " + summary;
            case HARVEST_CROP -> "Harvest " + summary;
            case BREED_ANIMAL -> "Breed " + summary;
            case COLLECT_FARM_PRODUCT -> "Collect " + summary;
            case CATCH_FISH -> targets.isEmpty() ? "Catch fish" : "Catch " + summary;
            case CRAFT_ITEM -> "Craft " + summary;
            case COLLECT_ITEM -> "Collect " + summary;
            case TRAVEL_DISTANCE -> "Travel";
            case DISCOVER_BIOME -> "Discover " + summary;
            case VISIT_WORLD -> "Visit " + summary;
            case VISIT_LOCATION -> "Visit " + targets.stream().findFirst()
                    .map(QuestObjectiveTemplate::locationLabel).orElse("a location");
            case PLACE_BLOCK -> "Place " + summary;
        };
    }

    /** "world,0,64,0,32" -> "World (0, 64, 0)". */
    public static String locationLabel(String target) {
        String[] parts = target.split(",");
        if (parts.length == 5) {
            return com.quest.util.TextUtil.humanize(parts[0]) + " (" + parts[1] + ", " + parts[2] + ", " + parts[3] + ")";
        }
        return target;
    }
}
