package com.quest.objective;

import com.quest.quest.QuestCategory;

/**
 * Every trackable objective. {@link TargetKind} describes what the {@code targets}
 * list of an objective contains so loaders and the GUI can validate and render it.
 */
public enum ObjectiveType {
    MINE_BLOCK(QuestCategory.MINING, TargetKind.MATERIAL),
    KILL_ENTITY(QuestCategory.COMBAT, TargetKind.ENTITY),
    HARVEST_CROP(QuestCategory.FARMING, TargetKind.MATERIAL),
    BREED_ANIMAL(QuestCategory.FARMING, TargetKind.ENTITY),
    COLLECT_FARM_PRODUCT(QuestCategory.FARMING, TargetKind.MATERIAL),
    CATCH_FISH(QuestCategory.FISHING, TargetKind.MATERIAL),
    CRAFT_ITEM(QuestCategory.CRAFTING, TargetKind.MATERIAL),
    COLLECT_ITEM(QuestCategory.GATHERING, TargetKind.MATERIAL),
    TRAVEL_DISTANCE(QuestCategory.EXPLORATION, TargetKind.NONE),
    DISCOVER_BIOME(QuestCategory.EXPLORATION, TargetKind.BIOME),
    VISIT_WORLD(QuestCategory.EXPLORATION, TargetKind.WORLD),
    VISIT_LOCATION(QuestCategory.EXPLORATION, TargetKind.LOCATION),
    PLACE_BLOCK(QuestCategory.BUILDING, TargetKind.MATERIAL);

    private final QuestCategory category;
    private final TargetKind targetKind;

    ObjectiveType(QuestCategory category, TargetKind targetKind) {
        this.category = category;
        this.targetKind = targetKind;
    }

    public QuestCategory category() {
        return category;
    }

    public TargetKind targetKind() {
        return targetKind;
    }

    /** Objectives with no targets match any value of their event type. */
    public boolean allowsEmptyTargets() {
        return this == CATCH_FISH || this == TRAVEL_DISTANCE;
    }

    public boolean isDistance() {
        return this == TRAVEL_DISTANCE;
    }

    public enum TargetKind {
        MATERIAL,
        ENTITY,
        BIOME,
        WORLD,
        LOCATION,
        NONE
    }
}
