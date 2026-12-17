package com.quest.chains;

import com.quest.QuestPlugin;
import com.quest.player.PlayerQuestCache;
import com.quest.quest.QuestCategory;
import com.quest.quest.QuestDifficulty;
import com.quest.quest.QuestInstance;
import com.quest.quest.QuestObjective;
import com.quest.quest.QuestObjectiveTemplate;
import com.quest.quest.QuestPeriod;
import com.quest.quest.QuestStatus;
import com.quest.storage.ChainRepository;

import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Starts chains, assigns one active stage quest per chain, advances progress when
 * a stage completes and resets non-continuing chains at their expiry boundary.
 */
public final class ChainManager {

    private final QuestPlugin plugin;
    private Map<String, QuestChain> chains;
    private final ChainRepository repository;
    private final Set<String> assigning = ConcurrentHashMap.newKeySet();

    public ChainManager(QuestPlugin plugin, Map<String, QuestChain> chains, ChainRepository repository) {
        this.plugin = plugin;
        this.chains = chains;
        this.repository = repository;
    }

    /** Swaps the loaded chain definitions on reload. */
    public void chains(Map<String, QuestChain> chains) {
        this.chains = chains;
    }

    public Map<String, QuestChain> chains() {
        return chains;
    }

    public QuestChain chain(String chainId) {
        return chains.get(chainId);
    }

    /** Player clicked a chain in the GUI. Main thread. */
    public void start(Player player, String chainId) {
        QuestChain chain = chains.get(chainId);
        if (chain == null) {
            return;
        }
        PlayerQuestCache cache = plugin.playerQuests().cache(player.getUniqueId());
        if (cache == null || !cache.loaded()) {
            return;
        }
        QuestChainProgress progress = cache.chain(chainId);
        if (progress != null && progress.status() == QuestChainProgress.ChainStatus.COMPLETED) {
            plugin.messages().send(player, "chain.already-completed", "chain", chain.name());
            return;
        }
        if (progress != null) {
            plugin.messages().send(player, "chain.already-started", "chain", chain.name());
            reconcile(player, cache);
            return;
        }
        progress = QuestChainProgress.start(player.getUniqueId(), chainId, Instant.now());
        cache.chain(progress);
        repository.save(progress);
        plugin.messages().send(player, "chain.started", "chain", chain.name());
        assignStage(player, chain, 0);
    }

    /** Ensures every started chain has exactly one live stage quest. Main thread. */
    public void reconcile(Player player, PlayerQuestCache cache) {
        Instant now = Instant.now();
        for (QuestChain chain : chains.values()) {
            QuestChainProgress progress = cache.chain(chain.id());
            if (progress == null || progress.status() == QuestChainProgress.ChainStatus.COMPLETED) {
                continue;
            }
            int currentStage = progress.currentStage();
            QuestInstance current = cache.quests().stream()
                    .filter(quest -> quest.isChainStage() && chain.id().equals(quest.chainId()))
                    .filter(quest -> quest.chainStage() == currentStage)
                    .findFirst().orElse(null);

            if (current != null && current.expiresAt() != null && !now.isBefore(current.expiresAt())) {
                cache.removeQuest(current.instanceId());
                plugin.questRepository().delete(current.instanceId());
                if (!chain.continueAcrossCycles()) {
                    progress = new QuestChainProgress(progress.playerUuid(), chain.id(), 0,
                            QuestChainProgress.ChainStatus.IN_PROGRESS, progress.startedAt(), now);
                    cache.chain(progress);
                    repository.save(progress);
                }
                current = null;
            }
            if (current == null) {
                assignStage(player, chain, progress.currentStage());
            }
        }
    }

    /** Called when a chain stage quest's objectives are all complete. Main thread. */
    public void onStageCompleted(Player player, QuestInstance stageQuest) {
        QuestChain chain = chains.get(stageQuest.chainId());
        if (chain == null) {
            return;
        }
        PlayerQuestCache cache = plugin.playerQuests().cache(player.getUniqueId());
        if (cache == null) {
            return;
        }
        QuestChainProgress progress = cache.chain(chain.id());
        if (progress == null || progress.status() == QuestChainProgress.ChainStatus.COMPLETED
                || progress.currentStage() != stageQuest.chainStage()) {
            // Duplicate or stale stage completion: never advance twice.
            return;
        }
        Instant now = Instant.now();
        if (chain.isFinalStage(stageQuest.chainStage())) {
            progress = new QuestChainProgress(progress.playerUuid(), chain.id(), progress.currentStage(),
                    QuestChainProgress.ChainStatus.COMPLETED, progress.startedAt(), now);
            cache.chain(progress);
            repository.save(progress);
            plugin.messages().send(player, "chain.completed", "chain", chain.name());
        } else {
            progress = progress.advance(chain.stageCount(), now);
            cache.chain(progress);
            repository.save(progress);
            plugin.messages().send(player, "chain.stage-completed",
                    "chain", chain.name(), "stage", String.valueOf(stageQuest.chainStage() + 1),
                    "stages", String.valueOf(chain.stageCount()));
            assignStage(player, chain, progress.currentStage());
        }
        plugin.guiManager().playSound(player, "complete");
    }

    private void assignStage(Player player, QuestChain chain, int stageIndex) {
        PlayerQuestCache cache = plugin.playerQuests().cache(player.getUniqueId());
        if (cache == null) {
            return;
        }
        boolean exists = cache.quests().stream().anyMatch(quest -> quest.isChainStage()
                && chain.id().equals(quest.chainId()) && quest.chainStage() == stageIndex
                && quest.status().isOpen());
        if (exists) {
            return;
        }
        String guardKey = player.getUniqueId() + ":" + chain.id() + ":" + stageIndex;
        if (!assigning.add(guardKey)) {
            return;
        }
        QuestInstance quest = buildStageQuest(player, chain, stageIndex);
        plugin.questRepository().saveNew(quest).whenComplete((ignored, error) -> {
            if (error != null) {
                assigning.remove(guardKey);
                plugin.getLogger().log(Level.SEVERE, "Could not save chain stage quest "
                        + chain.id() + " stage " + stageIndex, com.quest.storage.DatabaseManager.unwrap(error));
                return;
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                assigning.remove(guardKey);
                if (!player.isOnline()) {
                    return;
                }
                PlayerQuestCache currentCache = plugin.playerQuests().cache(player.getUniqueId());
                if (currentCache == null) {
                    return;
                }
                boolean alreadyThere = currentCache.quests().stream().anyMatch(q -> q.isChainStage()
                        && chain.id().equals(q.chainId()) && q.chainStage() == stageIndex);
                if (!alreadyThere) {
                    currentCache.addQuest(quest);
                    plugin.guiManager().refresh(player);
                }
            });
        });
    }

    private QuestInstance buildStageQuest(Player player, QuestChain chain, int stageIndex) {
        QuestChain.Stage stage = chain.stage(stageIndex);
        SplittableRandom random = new SplittableRandom(seed(player.getUniqueId(), chain.id(), stageIndex));
        List<QuestObjective> objectives = new ArrayList<>();
        for (QuestObjectiveTemplate template : stage.objectives()) {
            int amount = template.minAmount()
                    + random.nextInt(template.maxAmount() - template.minAmount() + 1);
            if (template.type() == com.quest.objective.ObjectiveType.DISCOVER_BIOME
                    || template.type() == com.quest.objective.ObjectiveType.VISIT_WORLD
                    || template.type() == com.quest.objective.ObjectiveType.VISIT_LOCATION) {
                amount = 1;
            }
            objectives.add(new QuestObjective(UUID.randomUUID().toString(), template.type(),
                    template.targets(), amount, template.describe(), template.world()));
        }
        Instant now = Instant.now();
        Instant expires = chain.continueAcrossCycles() ? null
                : plugin.cycleService().cycle(chain.resetPeriod(), now).end();
        QuestCategory category = stage.objectives().get(0).type().category();
        return new QuestInstance(UUID.randomUUID(), player.getUniqueId(),
                "chain:" + chain.id() + ":" + stageIndex,
                chain.name() + " - " + stage.name(), category, QuestDifficulty.NORMAL,
                QuestPeriod.CHAIN, "CHAIN:" + chain.id(), stage.reward(), now, expires,
                QuestStatus.ACTIVE, objectives, chain.id(), stageIndex);
    }

    private static long seed(UUID playerUuid, String chainId, int stageIndex) {
        long seed = playerUuid.getMostSignificantBits() ^ Long.rotateLeft(playerUuid.getLeastSignificantBits(), 29);
        seed ^= chainId.hashCode() * 0x9E3779B97F4A7C15L;
        seed ^= (stageIndex + 1L) * 0xC2B2AE3D27D4EB4FL;
        return seed;
    }
}
