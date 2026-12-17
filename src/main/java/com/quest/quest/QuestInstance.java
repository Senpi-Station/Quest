package com.quest.quest;

import com.quest.objective.ObjectiveType;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One assigned quest for one player. Holds its objectives and reward in memory;
 * persistence is handled by the storage layer.
 */
public final class QuestInstance {

    private final UUID instanceId;
    private final UUID playerUuid;
    private final String templateId;
    private final String questName;
    private final QuestCategory category;
    private final QuestDifficulty difficulty;
    private final QuestPeriod period;
    private final String cycleId;
    private final double reward;
    private final Instant assignedAt;
    private final Instant expiresAt;
    private final String chainId;
    private final int chainStage;
    private final List<QuestObjective> objectives;
    private QuestStatus status;

    public QuestInstance(UUID instanceId, UUID playerUuid, String templateId, String questName,
                         QuestCategory category, QuestDifficulty difficulty, QuestPeriod period,
                         String cycleId, double reward, Instant assignedAt, Instant expiresAt,
                         QuestStatus status, List<QuestObjective> objectives,
                         String chainId, int chainStage) {
        this.instanceId = instanceId;
        this.playerUuid = playerUuid;
        this.templateId = templateId;
        this.questName = questName;
        this.category = category;
        this.difficulty = difficulty;
        this.period = period;
        this.cycleId = cycleId;
        this.reward = Math.max(0, reward);
        this.assignedAt = assignedAt;
        this.expiresAt = expiresAt;
        this.status = status;
        this.objectives = new ArrayList<>(objectives);
        this.chainId = chainId;
        this.chainStage = chainStage;
    }

    public UUID instanceId() {
        return instanceId;
    }

    public UUID playerUuid() {
        return playerUuid;
    }

    public String templateId() {
        return templateId;
    }

    public String questName() {
        return questName;
    }

    public QuestCategory category() {
        return category;
    }

    public QuestDifficulty difficulty() {
        return difficulty;
    }

    public QuestPeriod period() {
        return period;
    }

    public String cycleId() {
        return cycleId;
    }

    public double reward() {
        return reward;
    }

    public Instant assignedAt() {
        return assignedAt;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public QuestStatus status() {
        return status;
    }

    public void status(QuestStatus status) {
        this.status = status;
    }

    public List<QuestObjective> objectives() {
        return List.copyOf(objectives);
    }

    public String chainId() {
        return chainId;
    }

    public boolean isChainStage() {
        return chainId != null;
    }

    public int chainStage() {
        return chainStage;
    }

    public int completedObjectives() {
        int done = 0;
        for (QuestObjective objective : objectives) {
            if (objective.isCompleted()) {
                done++;
            }
        }
        return done;
    }

    public boolean isComplete() {
        return !objectives.isEmpty() && completedObjectives() == objectives.size();
    }

    public double progressRatio() {
        double total = 0;
        for (QuestObjective objective : objectives) {
            total += objective.progressRatio();
        }
        return objectives.isEmpty() ? 0 : total / objectives.size();
    }

    /**
     * Applies progress to every matching objective. Returns the total applied.
     */
    public double addProgress(ObjectiveType type, String target, double amount) {
        double applied = 0;
        for (QuestObjective objective : objectives) {
            if (objective.matches(type, target)) {
                applied += objective.addProgress(amount);
            }
        }
        return applied;
    }

    /** Marks the quest COMPLETED when all objectives are done. Returns true on transition. */
    public boolean refreshCompletion() {
        if (status == QuestStatus.ACTIVE && isComplete()) {
            status = QuestStatus.COMPLETED;
            return true;
        }
        return false;
    }

    /**
     * Deep copy for asynchronous persistence: database threads never read objects
     * that the main thread can still mutate.
     */
    public QuestInstance snapshot() {
        List<QuestObjective> copies = new ArrayList<>(objectives.size());
        for (QuestObjective objective : objectives) {
            copies.add(new QuestObjective(objective.objectiveId(), objective.type(), objective.targets(),
                    objective.requiredAmount(), objective.displayName(), objective.world(),
                    objective.progress(), objective.isCompleted()));
        }
        return new QuestInstance(instanceId, playerUuid, templateId, questName, category, difficulty,
                period, cycleId, reward, assignedAt, expiresAt, status, copies, chainId, chainStage);
    }
}
