package com.quest.quest;

import com.quest.objective.ObjectiveType;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * A concrete objective on an assigned quest. Mutable progress, immutable identity.
 */
public final class QuestObjective {

    private final String objectiveId;
    private final ObjectiveType type;
    private final Set<String> targets;
    private final int requiredAmount;
    private final String displayName;
    private final String world;
    private double progress;
    private boolean completed;

    public QuestObjective(String objectiveId, ObjectiveType type, Collection<String> targets,
                          int requiredAmount, String displayName) {
        this(objectiveId, type, targets, requiredAmount, displayName, null);
    }

    public QuestObjective(String objectiveId, ObjectiveType type, Collection<String> targets,
                          int requiredAmount, String displayName, String world) {
        this(objectiveId, type, targets, requiredAmount, displayName, world, 0D, false);
    }

    public QuestObjective(String objectiveId, ObjectiveType type, Collection<String> targets,
                          int requiredAmount, String displayName, double progress, boolean completed) {
        this(objectiveId, type, targets, requiredAmount, displayName, null, progress, completed);
    }

    public QuestObjective(String objectiveId, ObjectiveType type, Collection<String> targets,
                          int requiredAmount, String displayName, String world,
                          double progress, boolean completed) {
        this.objectiveId = objectiveId;
        this.type = type;
        this.requiredAmount = Math.max(1, requiredAmount);
        this.displayName = displayName;
        this.world = world == null || world.isBlank() ? null : world.trim().toUpperCase(Locale.ROOT);
        LinkedHashSet<String> canonical = new LinkedHashSet<>();
        if (targets != null) {
            for (String target : targets) {
                if (target != null && !target.isBlank()) {
                    canonical.add(target.toUpperCase(Locale.ROOT));
                }
            }
        }
        this.targets = Set.copyOf(canonical);
        this.progress = Math.max(0, Math.min(progress, this.requiredAmount));
        this.completed = completed || this.progress >= this.requiredAmount;
    }

    public String objectiveId() {
        return objectiveId;
    }

    public ObjectiveType type() {
        return type;
    }

    public Set<String> targets() {
        return targets;
    }

    public int requiredAmount() {
        return requiredAmount;
    }

    public String displayName() {
        return displayName;
    }

    public String world() {
        return world;
    }

    public double progress() {
        return progress;
    }

    public int displayProgress() {
        return (int) Math.floor(progress);
    }

    public boolean isCompleted() {
        return completed;
    }

    public boolean matches(ObjectiveType eventType, String target) {
        return matches(eventType, target, null);
    }

    /** True when the event matches this objective's type, target group and world condition. */
    public boolean matches(ObjectiveType eventType, String target, String worldName) {
        if (type != eventType || !matchesWorld(worldName)) {
            return false;
        }
        if (targets.isEmpty() || type.isDistance()) {
            return true;
        }
        return target != null && targets.contains(target.toUpperCase(Locale.ROOT));
    }

    public boolean matchesWorld(String worldName) {
        return world == null || (worldName != null && world.equalsIgnoreCase(worldName));
    }

    /** Adds progress, clamping at the required amount. Returns the amount actually applied. */
    public double addProgress(double amount) {
        if (completed || amount <= 0) {
            return 0;
        }
        double before = progress;
        progress = Math.min(requiredAmount, progress + amount);
        if (progress >= requiredAmount) {
            completed = true;
        }
        return progress - before;
    }

    public double progressRatio() {
        return requiredAmount <= 0 ? 1D : Math.min(1D, progress / requiredAmount);
    }
}
