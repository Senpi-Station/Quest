package com.quest.player;

import com.quest.QuestPlugin;
import com.quest.chains.QuestChainProgress;
import com.quest.quest.QuestInstance;
import com.quest.quest.QuestPeriod;
import com.quest.quest.QuestStatus;
import com.quest.storage.QuestRepository;
import com.quest.util.MessageUtil;

import org.bukkit.entity.Player;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.stream.Collectors;

/**
 * Owns player caches: async load on join, cycle checks, generation of missing
 * daily/weekly quests, dirty saving and quest completion.
 */
public final class PlayerQuestManager {

    private record LoadedData(List<QuestInstance> quests, List<QuestChainProgress> chains,
                              QuestRepository.PlayerStats stats) {
    }

    private record QuestChainData(List<QuestInstance> quests, List<QuestChainProgress> chains) {
    }

    private record Need(QuestPeriod period, String cycleId, Instant expiresAt, int missing,
                        Set<String> activeTemplates) {
    }

    private final QuestPlugin plugin;
    private final Map<UUID, PlayerQuestCache> caches = new ConcurrentHashMap<>();
    /** Single-flight generation per player, independent of cache instances (reconnects). */
    private final Set<UUID> generating = ConcurrentHashMap.newKeySet();

    public PlayerQuestManager(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    public PlayerQuestCache cache(UUID playerUuid) {
        return caches.get(playerUuid);
    }

    // ------------------------------------------------------------- lifecycle

    public void onJoin(Player player) {
        UUID uuid = player.getUniqueId();
        plugin.playerRepository().touch(uuid, player.getName(), Instant.now());
        CompletableFuture<List<QuestInstance>> questsFuture = plugin.questRepository().loadOpen(uuid);
        CompletableFuture<List<QuestChainProgress>> chainsFuture = plugin.chainRepository().loadAll(uuid);
        CompletableFuture<QuestRepository.PlayerStats> statsFuture = plugin.questRepository().stats(uuid);
        questsFuture.thenCombine(chainsFuture, QuestChainData::new)
                .thenCombine(statsFuture, (data, stats) ->
                        new LoadedData(data.quests(), data.chains(), stats))
                .whenComplete((data, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.SEVERE, "Could not load quest data for " + player.getName(),
                        com.quest.storage.DatabaseManager.unwrap(error));
                return;
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                PlayerQuestCache cache = new PlayerQuestCache(uuid);
                data.quests().forEach(cache::addQuest);
                data.chains().forEach(cache::chain);
                cache.totalCompleted(data.stats().completed());
                cache.totalEarned(data.stats().totalEarned());
                caches.put(uuid, cache);
                cache.loaded(true);
                // Paid chain stages are no longer needed: chain progress and history keep the record.
                for (QuestInstance quest : cache.quests(QuestPeriod.CHAIN)) {
                    if (quest.status() == QuestStatus.REWARDED) {
                        cache.removeQuest(quest.instanceId());
                        plugin.questRepository().delete(quest.instanceId());
                    }
                }
                ensureAssignments(player, cache);
                plugin.chainManager().reconcile(player, cache);
                plugin.rewardService().retryPending(player);
                plugin.guiManager().refresh(player);
            });
        });
    }

    public void onQuit(Player player) {
        PlayerQuestCache cache = caches.remove(player.getUniqueId());
        if (cache != null) {
            saveDirty(cache);
        }
    }

    // ---------------------------------------------------------- cycle check

    /**
     * Expires quests from older cycles and generates missing quests for the
     * current daily/weekly cycle. Safe to call repeatedly: it only acts when the
     * stored cycle id differs from the computed one or slots are empty.
     */
    public void ensureAssignments(Player player, PlayerQuestCache cache) {
        if (!cache.loaded() || generating.contains(player.getUniqueId())) {
            return;
        }
        Instant now = Instant.now();
        List<Need> needs = new ArrayList<>();
        for (QuestPeriod period : List.of(QuestPeriod.DAILY, QuestPeriod.WEEKLY)) {
            var cycle = plugin.cycleService().cycle(period, now);
            boolean hasStale = false;
            for (QuestInstance quest : cache.quests(period)) {
                if (!quest.cycleId().equals(cycle.id())) {
                    cache.removeQuest(quest.instanceId());
                    hasStale = true;
                }
            }
            if (hasStale) {
                plugin.questRepository().expireOtherCycles(player.getUniqueId(), period, cycle.id());
            }
            List<QuestInstance> current = cache.quests(period).stream()
                    .filter(quest -> quest.cycleId().equals(cycle.id())).toList();
            int missing = plugin.configManager().generation().countFor(period) - current.size();
            if (missing > 0) {
                needs.add(new Need(period, cycle.id(), cycle.end(), missing,
                        current.stream().map(QuestInstance::templateId).collect(Collectors.toSet())));
            }
        }
        if (!needs.isEmpty()) {
            generateMissing(player, cache, needs, now);
        }
    }

    private void generateMissing(Player player, PlayerQuestCache cache, List<Need> needs, Instant now) {
        if (!generating.add(player.getUniqueId())) {
            return;
        }
        int days = plugin.configManager().recentTemplateAvoidanceDays();
        CompletableFuture<Set<String>> recentFuture = days <= 0
                ? CompletableFuture.completedFuture(Set.of())
                : plugin.questRepository().recentTemplateIds(player.getUniqueId(),
                        now.minus(Duration.ofDays(days)), 50);
        recentFuture.thenCompose(recent -> {
            List<CompletableFuture<Void>> saves = new ArrayList<>();
            List<QuestInstance> created = new ArrayList<>();
            for (Need need : needs) {
                List<QuestInstance> generated = plugin.generator().generate(player.getUniqueId(),
                        need.period(), need.cycleId(), now, need.expiresAt(),
                        new java.util.ArrayList<>(plugin.questTemplates().values()),
                        plugin.configManager().generation(), recent, need.activeTemplates(), need.missing());
                for (QuestInstance quest : generated) {
                    created.add(quest);
                    saves.add(plugin.questRepository().saveNew(quest));
                }
            }
            return CompletableFuture.allOf(saves.toArray(new CompletableFuture[0]))
                    .thenApply(ignored -> created);
        }).whenComplete((created, error) -> {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                try {
                    if (error != null) {
                        plugin.getLogger().log(Level.SEVERE, "Quest generation failed for " + player.getName(),
                                com.quest.storage.DatabaseManager.unwrap(error));
                        return;
                    }
                    if (!player.isOnline()) {
                        return;
                    }
                    // The player may have reconnected meanwhile: merge into the live cache.
                    PlayerQuestCache current = caches.get(player.getUniqueId());
                    if (current == null) {
                        return;
                    }
                    for (QuestInstance quest : created) {
                        boolean exists = current.quests(quest.period()).stream()
                                .anyMatch(existing -> existing.templateId().equals(quest.templateId())
                                        && existing.cycleId().equals(quest.cycleId()));
                        if (!exists) {
                            current.addQuest(quest);
                        }
                    }
                    plugin.guiManager().refresh(player);
                } finally {
                    generating.remove(player.getUniqueId());
                }
            });
        });
    }

    // ------------------------------------------------------------- completion

    /** Called when a quest's last objective was completed. Main thread. */
    public void handleCompletion(Player player, QuestInstance quest) {
        Instant now = Instant.now();
        QuestInstance snapshot = quest.snapshot();
        plugin.questRepository().saveProgress(snapshot);
        plugin.questRepository().addHistory(snapshot, now, "PENDING");
        plugin.rewardService().requestReward(snapshot);
        if (quest.isChainStage()) {
            plugin.chainManager().onStageCompleted(player, quest);
        }
        plugin.messages().send(player, "quest.completed",
                "quest", quest.questName(),
                "reward", plugin.economyManager().format(quest.reward()));
        if (plugin.configManager().titleNotifications()) {
            java.util.Map<String, String> titlePlaceholders = MessageUtil.placeholders(
                    "quest", quest.questName(),
                    "reward", plugin.economyManager().format(quest.reward()));
            player.showTitle(net.kyori.adventure.title.Title.title(
                    plugin.messages().get("quest.complete-title", titlePlaceholders),
                    plugin.messages().get("quest.complete-subtitle", titlePlaceholders)));
        }
        plugin.guiManager().playSound(player, "complete");
        plugin.guiManager().refresh(player);
    }

    // ---------------------------------------------------------------- saving

    public void saveDirty(PlayerQuestCache cache) {
        for (QuestInstance snapshot : cache.drainDirty()) {
            plugin.questRepository().saveProgress(snapshot).exceptionally(error -> {
                plugin.getLogger().log(Level.SEVERE, "Could not save quest progress for "
                        + snapshot.questName(), com.quest.storage.DatabaseManager.unwrap(error));
                return null;
            });
        }
    }

    /** Saves one quest right away (used when an objective completes). */
    public void saveNow(QuestInstance quest) {
        plugin.questRepository().saveProgress(quest.snapshot()).exceptionally(error -> {
            plugin.getLogger().log(Level.SEVERE, "Could not save quest progress for "
                    + quest.questName(), com.quest.storage.DatabaseManager.unwrap(error));
            return null;
        });
    }

    public void saveAll() {
        for (PlayerQuestCache cache : caches.values()) {
            saveDirty(cache);
        }
    }

    // ------------------------------------------------------------ admin ops

    /**
     * Expires every timed quest of a player and regenerates the current cycle when
     * the player is online. Async.
     */
    public void reset(UUID playerUuid, boolean deleteInsteadOfExpire) {
        CompletableFuture<Integer> work = deleteInsteadOfExpire
                ? plugin.questRepository().deleteTimed(playerUuid)
                : plugin.questRepository().expireAllTimed(playerUuid);
        work.whenComplete((affected, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.SEVERE, "Could not reset quests for " + playerUuid,
                        com.quest.storage.DatabaseManager.unwrap(error));
                return;
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                Player player = plugin.getServer().getPlayer(playerUuid);
                if (player == null) {
                    return;
                }
                PlayerQuestCache cache = cache(playerUuid);
                if (cache == null) {
                    return;
                }
                for (QuestPeriod period : List.of(QuestPeriod.DAILY, QuestPeriod.WEEKLY)) {
                    for (QuestInstance quest : cache.quests(period)) {
                        cache.removeQuest(quest.instanceId());
                    }
                }
                ensureAssignments(player, cache);
                // A generation that was already running may have kept the cache busy;
                // try again shortly so an admin reset always ends in fresh quests.
                plugin.getServer().getScheduler().runTaskLater(plugin,
                        () -> ensureAssignments(player, cache), 40L);
                plugin.guiManager().refresh(player);
            });
        });
    }
}
