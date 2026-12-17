package com.quest.generation;

import com.quest.quest.QuestCategory;
import com.quest.quest.QuestDifficulty;
import com.quest.quest.QuestPeriod;

import java.util.EnumMap;
import java.util.Map;

/**
 * Tunables for quest generation, read from config.yml.
 */
public record GenerationSettings(
        int dailyCount,
        int weeklyCount,
        Map<QuestDifficulty, Integer> difficultyWeights,
        Map<QuestCategory, Integer> categoryWeights,
        int maxPerCategory,
        double rewardMultiplier) {

    public GenerationSettings {
        if (dailyCount < 0 || weeklyCount < 0) {
            throw new IllegalArgumentException("quest counts must be >= 0");
        }
        difficultyWeights = difficultyWeights == null ? Map.of() : Map.copyOf(difficultyWeights);
        categoryWeights = categoryWeights == null ? Map.of() : Map.copyOf(categoryWeights);
        if (maxPerCategory < 0) {
            throw new IllegalArgumentException("maxPerCategory must be >= 0");
        }
        if (!(rewardMultiplier >= 0) || Double.isNaN(rewardMultiplier) || Double.isInfinite(rewardMultiplier)) {
            throw new IllegalArgumentException("rewardMultiplier must be a finite number >= 0");
        }
    }

    public int countFor(QuestPeriod period) {
        return switch (period) {
            case DAILY -> dailyCount;
            case WEEKLY -> weeklyCount;
            case CHAIN -> 1;
        };
    }

    public int difficultyWeight(QuestDifficulty difficulty) {
        return difficultyWeights.getOrDefault(difficulty, 10);
    }

    public int categoryWeight(QuestCategory category) {
        return categoryWeights.getOrDefault(category, 10);
    }

    public static GenerationSettings defaults() {
        Map<QuestDifficulty, Integer> difficulty = new EnumMap<>(QuestDifficulty.class);
        difficulty.put(QuestDifficulty.EASY, 40);
        difficulty.put(QuestDifficulty.NORMAL, 30);
        difficulty.put(QuestDifficulty.HARD, 20);
        difficulty.put(QuestDifficulty.EPIC, 10);
        Map<QuestCategory, Integer> category = new EnumMap<>(QuestCategory.class);
        for (QuestCategory value : QuestCategory.values()) {
            category.put(value, 10);
        }
        return new GenerationSettings(7, 5, difficulty, category, 3, 1.0);
    }
}
