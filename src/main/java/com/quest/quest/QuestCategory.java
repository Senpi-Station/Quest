package com.quest.quest;

/**
 * Quest categories. Icons are resolved from gui.yml, so this enum stays free of
 * Bukkit types and can be used in unit tests.
 */
public enum QuestCategory {
    MINING("Mining", "Break blocks and mine ores"),
    COMBAT("Combat", "Defeat hostile creatures"),
    FARMING("Farming", "Harvest, breed and gather farm goods"),
    FISHING("Fishing", "Catch fish and treasures"),
    CRAFTING("Crafting", "Craft useful items"),
    GATHERING("Gathering", "Collect materials and drops"),
    EXPLORATION("Exploration", "Travel, discover biomes and visit worlds"),
    BUILDING("Building", "Place blocks and build structures");

    private final String displayName;
    private final String description;

    QuestCategory(String displayName, String description) {
        this.displayName = displayName;
        this.description = description;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }
}
