package com.quest.objective;

import com.quest.QuestPlugin;
import com.quest.player.PlayerQuestCache;
import com.quest.quest.QuestInstance;
import com.quest.quest.QuestObjective;
import com.quest.util.MessageUtil;

import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Central entry point for objective progress. Each event is applied at most once
 * per objective, and only to the player's loaded quests.
 */
public final class ObjectiveService {

    private final QuestPlugin plugin;

    public ObjectiveService(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    public void handle(Player player, ObjectiveType type, Collection<String> targets, double amount) {
        if (player == null || type == null || targets == null || amount <= 0) {
            return;
        }
        PlayerQuestCache cache = plugin.playerQuests().cache(player.getUniqueId());
        if (cache == null || !cache.loaded()) {
            return;
        }
        List<PlayerQuestCache.ObjectiveRef> refs = cache.lookup(type, targets);
        if (refs.isEmpty()) {
            return;
        }
        Set<QuestInstance> changed = new LinkedHashSet<>();
        List<QuestObjective> completedNow = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String worldName = player.getWorld().getName().toUpperCase(java.util.Locale.ROOT);
        for (PlayerQuestCache.ObjectiveRef ref : refs) {
            String key = ref.quest().instanceId() + ":" + ref.objective().objectiveId();
            if (!seen.add(key) || !ref.objective().matchesWorld(worldName)) {
                continue;
            }
            if (ref.objective().addProgress(amount) > 0) {
                changed.add(ref.quest());
                if (ref.objective().isCompleted()) {
                    completedNow.add(ref.objective());
                    // Persist immediately: losing progress on a crash is worse than one extra write.
                    plugin.playerQuests().saveNow(ref.quest());
                }
            }
        }
        if (plugin.configManager().actionbarNotifications()) {
            for (QuestObjective objective : completedNow) {
                player.sendActionBar(plugin.messages().get("objective.completed-actionbar",
                        MessageUtil.placeholders(
                                "objective", objective.displayName(),
                                "progress", String.valueOf(objective.displayProgress()),
                                "required", String.valueOf(objective.requiredAmount()))));
            }
        }
        for (QuestInstance quest : changed) {
            cache.markDirty(quest.instanceId());
            if (quest.refreshCompletion()) {
                plugin.playerQuests().handleCompletion(player, quest);
            }
        }
        if (plugin.debug() && !changed.isEmpty()) {
            plugin.getLogger().info("Objective progress: " + type + " " + targets + " x" + amount
                    + " -> " + changed.size() + " quest(s)");
        }
    }

    public void handle(Player player, ObjectiveType type, String target, double amount) {
        handle(player, type, target == null ? List.of("*") : List.of(target), amount);
    }

    /**
     * Proximity objectives cannot be matched by target key alone: the player's
     * position decides. Called (throttled) when the player enters a new block.
     */
    public void handleLocation(Player player) {
        if (player == null) {
            return;
        }
        PlayerQuestCache cache = plugin.playerQuests().cache(player.getUniqueId());
        if (cache == null || !cache.loaded()) {
            return;
        }
        String worldName = player.getWorld().getName().toUpperCase(java.util.Locale.ROOT);
        for (PlayerQuestCache.ObjectiveRef ref : cache.objectivesOfType(ObjectiveType.VISIT_LOCATION)) {
            if (!ref.objective().matchesWorld(worldName)) {
                continue;
            }
            boolean near = ref.objective().targets().stream()
                    .anyMatch(target -> isNear(target, player.getLocation()));
            if (near && ref.objective().addProgress(1) > 0) {
                cache.markDirty(ref.quest().instanceId());
                if (ref.quest().refreshCompletion()) {
                    plugin.playerQuests().handleCompletion(player, ref.quest());
                }
            }
        }
    }

    private static boolean isNear(String target, org.bukkit.Location location) {
        String[] parts = target.split(",");
        if (parts.length != 5) {
            return false;
        }
        if (!parts[0].equalsIgnoreCase(location.getWorld().getName())) {
            return false;
        }
        try {
            double x = Double.parseDouble(parts[1]);
            double y = Double.parseDouble(parts[2]);
            double z = Double.parseDouble(parts[3]);
            double radius = Double.parseDouble(parts[4]);
            double dx = location.getX() - x;
            double dy = location.getY() - y;
            double dz = location.getZ() - z;
            return dx * dx + dy * dy + dz * dz <= radius * radius;
        } catch (NumberFormatException exception) {
            return false;
        }
    }
}
