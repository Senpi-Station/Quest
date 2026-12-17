package com.quest.quest;

import java.util.List;
import java.util.Set;

/**
 * An immutable quest definition loaded from quests.yml. Instances are created
 * from templates by the generator with randomized amounts and rewards.
 */
public record QuestTemplate(
        String id,
        String name,
        QuestCategory category,
        QuestDifficulty difficulty,
        int weight,
        Set<QuestPeriod> periods,
        double minReward,
        double maxReward,
        List<QuestObjectiveTemplate> objectives) {

    public QuestTemplate {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("template id must not be blank");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("template " + id + " has no name");
        }
        if (category == null || difficulty == null) {
            throw new IllegalArgumentException("template " + id + " needs a category and difficulty");
        }
        if (weight < 1) {
            throw new IllegalArgumentException("template " + id + " weight must be >= 1");
        }
        periods = periods == null || periods.isEmpty() ? Set.of(QuestPeriod.DAILY, QuestPeriod.WEEKLY) : Set.copyOf(periods);
        if (minReward < 0 || maxReward < minReward) {
            throw new IllegalArgumentException("template " + id + " has an invalid reward range");
        }
        if (objectives == null || objectives.isEmpty()) {
            throw new IllegalArgumentException("template " + id + " has no objectives");
        }
        objectives = List.copyOf(objectives);
    }

    public boolean supports(QuestPeriod period) {
        return periods.contains(period);
    }
}
