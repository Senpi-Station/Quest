package com.quest.chains;

import com.quest.quest.QuestObjectiveTemplate;
import com.quest.quest.QuestPeriod;

import java.util.List;

/**
 * A chain of quest stages. Completing stage N unlocks stage N+1; progress is
 * stored per player in SQLite.
 */
public record QuestChain(String id, String name, String description, String icon,
                         boolean continueAcrossCycles, QuestPeriod resetPeriod,
                         List<Stage> stages) {

    public record Stage(String name, double reward, List<QuestObjectiveTemplate> objectives) {
        public Stage {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("chain stage needs a name");
            }
            if (Double.isNaN(reward) || reward < 0 || Double.isInfinite(reward)) {
                throw new IllegalArgumentException("chain stage reward must be finite and >= 0");
            }
            if (objectives == null || objectives.isEmpty()) {
                throw new IllegalArgumentException("chain stage " + name + " has no objectives");
            }
            objectives = List.copyOf(objectives);
        }
    }

    public QuestChain {
        if (stages == null || stages.isEmpty()) {
            throw new IllegalArgumentException("chain " + id + " has no stages");
        }
        if (resetPeriod == null || !resetPeriod.isTimed()) {
            throw new IllegalArgumentException("chain " + id + " reset-period must be DAILY or WEEKLY");
        }
        stages = List.copyOf(stages);
    }

    public int stageCount() {
        return stages.size();
    }

    public Stage stage(int index) {
        return stages.get(index);
    }

    public boolean isFinalStage(int index) {
        return index >= stages.size() - 1;
    }
}
