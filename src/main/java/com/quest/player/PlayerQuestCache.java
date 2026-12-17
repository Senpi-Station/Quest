package com.quest.player;

import com.quest.chains.QuestChainProgress;
import com.quest.objective.ObjectiveType;
import com.quest.quest.QuestInstance;
import com.quest.quest.QuestObjective;
import com.quest.quest.QuestPeriod;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Per-player in-memory state. Main-thread only (except the volatile flags).
 * Objectives are indexed by type + target so a block break event costs one map
 * lookup instead of scanning every quest.
 */
public final class PlayerQuestCache {

    public record ObjectiveRef(QuestInstance quest, QuestObjective objective) {
    }

    private final UUID playerUuid;
    private final Map<UUID, QuestInstance> quests = new LinkedHashMap<>();
    private final Map<String, QuestChainProgress> chains = new HashMap<>();
    private final Set<UUID> dirty = new LinkedHashSet<>();
    private final Map<ObjectiveType, Map<String, List<ObjectiveRef>>> index = new EnumMap<>(ObjectiveType.class);
    private volatile boolean loaded;
    private int totalCompleted;
    private double totalEarned;

    public PlayerQuestCache(UUID playerUuid) {
        this.playerUuid = playerUuid;
    }

    public UUID playerUuid() {
        return playerUuid;
    }

    public boolean loaded() {
        return loaded;
    }

    public void loaded(boolean loaded) {
        this.loaded = loaded;
    }

    public void addQuest(QuestInstance quest) {
        quests.put(quest.instanceId(), quest);
        reindex();
    }

    public void removeQuest(UUID instanceId) {
        if (quests.remove(instanceId) != null) {
            reindex();
        }
    }

    public QuestInstance quest(UUID instanceId) {
        return quests.get(instanceId);
    }

    public List<QuestInstance> quests() {
        return List.copyOf(quests.values());
    }

    public List<QuestInstance> quests(QuestPeriod period) {
        return quests.values().stream().filter(quest -> quest.period() == period).toList();
    }

    public Map<String, QuestChainProgress> chains() {
        return chains;
    }

    public QuestChainProgress chain(String chainId) {
        return chains.get(chainId);
    }

    public void chain(QuestChainProgress progress) {
        chains.put(progress.chainId(), progress);
    }

    public void markDirty(UUID instanceId) {
        dirty.add(instanceId);
    }

    /** Snapshots dirty quests and clears the flag set. */
    public List<QuestInstance> drainDirty() {
        List<QuestInstance> snapshot = new ArrayList<>(dirty.size());
        for (UUID id : dirty) {
            QuestInstance quest = quests.get(id);
            if (quest != null) {
                snapshot.add(quest.snapshot());
            }
        }
        dirty.clear();
        return snapshot;
    }

    public int totalCompleted() {
        return totalCompleted;
    }

    public void totalCompleted(int totalCompleted) {
        this.totalCompleted = totalCompleted;
    }

    public double totalEarned() {
        return totalEarned;
    }

    public void totalEarned(double totalEarned) {
        this.totalEarned = totalEarned;
    }

    /**
     * All objectives that can accept an event with any of the given target keys.
     * Each objective appears at most once even when several targets match.
     */
    public List<ObjectiveRef> lookup(ObjectiveType type, Collection<String> targets) {
        Map<String, List<ObjectiveRef>> byTarget = index.get(type);
        if (byTarget == null || byTarget.isEmpty()) {
            return List.of();
        }
        Map<String, ObjectiveRef> merged = new LinkedHashMap<>();
        for (String target : targets) {
            collect(byTarget.get(target.toUpperCase(Locale.ROOT)), merged);
        }
        collect(byTarget.get("*"), merged);
        return List.copyOf(merged.values());
    }

    /** Every objective of one type, deduplicated (used by proximity objectives). */
    public List<ObjectiveRef> objectivesOfType(ObjectiveType type) {
        Map<String, List<ObjectiveRef>> byTarget = index.get(type);
        if (byTarget == null || byTarget.isEmpty()) {
            return List.of();
        }
        Map<String, ObjectiveRef> merged = new LinkedHashMap<>();
        for (List<ObjectiveRef> refs : byTarget.values()) {
            collect(refs, merged);
        }
        return List.copyOf(merged.values());
    }

    private void collect(List<ObjectiveRef> refs, Map<String, ObjectiveRef> merged) {
        if (refs == null) {
            return;
        }
        for (ObjectiveRef ref : refs) {
            merged.putIfAbsent(ref.quest().instanceId() + ":" + ref.objective().objectiveId(), ref);
        }
    }

    private void reindex() {
        index.clear();
        for (QuestInstance quest : quests.values()) {
            if (!quest.status().isOpen()) {
                continue;
            }
            for (QuestObjective objective : quest.objectives()) {
                if (objective.isCompleted()) {
                    continue;
                }
                List<String> keys = objective.targets().isEmpty() || objective.type().isDistance()
                        ? List.of("*") : List.copyOf(objective.targets());
                for (String key : keys) {
                    index.computeIfAbsent(objective.type(), type -> new HashMap<>())
                            .computeIfAbsent(key, target -> new ArrayList<>())
                            .add(new ObjectiveRef(quest, objective));
                }
            }
        }
    }
}
