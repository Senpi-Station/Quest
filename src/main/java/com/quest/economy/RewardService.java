package com.quest.economy;

import com.quest.QuestPlugin;
import com.quest.quest.QuestInstance;
import com.quest.quest.QuestPeriod;
import com.quest.quest.QuestStatus;
import com.quest.storage.QuestRepository;
import com.quest.storage.RewardRepository;

import net.milkbowl.vault.economy.EconomyResponse;

import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Pays quest rewards through Vault with a durable transaction per quest.
 *
 * <p>Payment order: persist PENDING, persist PROCESSING, call Vault, persist PAID or
 * FAILED with the provider response. A crash after PROCESSING leaves an ambiguous row
 * that is flagged NEEDS_RECONCILIATION at startup and only resolved by an admin. The
 * unique index on quest_instance_id makes double payment impossible through this path.</p>
 */
public final class RewardService {

    public enum ReconcileAction {
        MARK_PAID,
        RETRY,
        MARK_FAILED
    }

    private record AttemptResult(boolean success, String response) {
    }

    private final QuestPlugin plugin;
    private final RewardRepository repository;
    private final QuestRepository questRepository;
    private final EconomyManager economy;
    private final Set<String> recentTransactionIds = ConcurrentHashMap.newKeySet();
    /** Quest instances with a payment attempt in flight, so overlapping retries cannot double-pay. */
    private final Set<UUID> paying = ConcurrentHashMap.newKeySet();

    public RewardService(QuestPlugin plugin, RewardRepository repository, QuestRepository questRepository,
                         EconomyManager economy) {
        this.plugin = plugin;
        this.repository = repository;
        this.questRepository = questRepository;
        this.economy = economy;
    }

    public Set<String> recentTransactionIds() {
        return recentTransactionIds;
    }

    /** Starts the durable payment flow for a completed quest. Main thread. */
    public void requestReward(QuestInstance quest) {
        RewardTransaction pending = RewardTransaction.pending(quest.playerUuid(), quest.instanceId(),
                quest.reward(), plugin.configManager().economy().currencyName(), Instant.now());
        recentTransactionIds.add(pending.transactionId());
        repository.createIfAbsent(pending).whenComplete((created, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.SEVERE, "Could not record reward transaction for " + quest.questName(),
                        com.quest.storage.DatabaseManager.unwrap(error));
                return;
            }
            if (!created) {
                plugin.getLogger().info("Reward for quest instance " + quest.instanceId()
                        + " already has a transaction; not paying twice.");
                return;
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> attempt(pending));
        });
    }

    /** Retries definitely-not-paid PENDING rows when a player joins. Main thread. */
    public void retryPending(Player player) {
        repository.pendingFor(player.getUniqueId()).thenAccept(transactions -> {
            if (transactions.isEmpty()) {
                return;
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                for (RewardTransaction transaction : transactions) {
                    attempt(transaction);
                }
            });
        }).exceptionally(error -> {
            logFailure("Could not load pending reward transactions", error);
            return null;
        });
    }

    private void attempt(RewardTransaction pending) {
        if (!paying.add(pending.questInstanceId())) {
            return; // an attempt for this quest is already running
        }
        Player player = plugin.getServer().getPlayer(pending.playerUuid());
        if (player == null) {
            paying.remove(pending.questInstanceId());
            plugin.getLogger().warning("Reward " + pending.transactionId()
                    + " is pending but its player is offline; it will be retried on join.");
            return;
        }
        if (pending.amount() <= 0) {
            Instant now = Instant.now();
            RewardTransaction processing = pending.transition(TransactionStatus.PROCESSING, "zero reward", now);
            RewardTransaction paid = processing.transition(TransactionStatus.PAID,
                    "no deposit required (zero reward)", now);
            repository.update(paid).whenComplete((ignored, error) ->
                    finishPayment(paid, error, false));
            return;
        }
        if (!economy.isAvailable()) {
            fail(pending, "Vault economy provider unavailable");
            return;
        }
        RewardTransaction processing = pending.transition(TransactionStatus.PROCESSING,
                "deposit attempt started", Instant.now());
        repository.update(processing).whenComplete((ignored, error) -> {
            if (error != null) {
                paying.remove(pending.questInstanceId());
                logFailure("Could not mark reward " + processing.transactionId() + " as PROCESSING", error);
                return;
            }
            plugin.getServer().getScheduler().runTask(plugin, () -> deposit(processing));
        });
    }

    private void deposit(RewardTransaction processing) {
        AttemptResult result;
        try {
            EconomyResponse response = economy.deposit(processing.playerUuid(), processing.amount());
            result = response.transactionSuccess()
                    ? new AttemptResult(true, "deposit ok; new balance " + economy.format(response.balance))
                    : new AttemptResult(false, "deposit failed: " + response.errorMessage);
        } catch (RuntimeException exception) {
            result = new AttemptResult(false, "deposit threw: " + exception);
        }
        if (result.success()) {
            RewardTransaction paid = processing.transition(TransactionStatus.PAID, result.response(), Instant.now());
            repository.update(paid).whenComplete((ignored, error) -> finishPayment(paid, error, true));
        } else {
            fail(processing, result.response());
        }
    }

    private void fail(RewardTransaction transaction, String response) {
        RewardTransaction failed = transaction.transition(TransactionStatus.FAILED, response, Instant.now());
        repository.update(failed).whenComplete((ignored, error) -> {
            paying.remove(failed.questInstanceId());
            if (error != null) {
                logFailure("Could not persist FAILED reward " + failed.transactionId(), error);
                return;
            }
            questRepository.updateHistoryRewardStatus(failed.questInstanceId(), "FAILED");
            plugin.getServer().getScheduler().runTask(plugin,
                    () -> onFailed(failed, response));
        });
    }

    private void finishPayment(RewardTransaction paid, Throwable error, boolean deposited) {
        paying.remove(paid.questInstanceId());
        if (error != null) {
            logFailure("CRITICAL: payment " + (deposited ? "was made" : "finished")
                    + " but transaction " + paid.transactionId() + " could not be marked PAID. "
                    + "It is flagged for reconciliation.", error);
            return;
        }
        questRepository.updateHistoryRewardStatus(paid.questInstanceId(), "PAID");
        questRepository.updateStatus(paid.questInstanceId(), QuestStatus.REWARDED);
        applyPaid(paid);
    }

    /** Updates the live cache and tells the player. Safe from any thread. */
    private void applyPaid(RewardTransaction paid) {
        if (!plugin.getServer().isPrimaryThread()) {
            plugin.getServer().getScheduler().runTask(plugin, () -> applyPaid(paid));
            return;
        }
        Player player = plugin.getServer().getPlayer(paid.playerUuid());
        if (player == null) {
            return;
        }
        var cache = plugin.playerQuests().cache(player.getUniqueId());
        if (cache != null) {
            QuestInstance quest = cache.quest(paid.questInstanceId());
            if (quest != null) {
                quest.status(QuestStatus.REWARDED);
                if (quest.period() == QuestPeriod.CHAIN) {
                    // The chain table and history keep the record; the stage row is done.
                    cache.removeQuest(quest.instanceId());
                    plugin.questRepository().delete(quest.instanceId());
                }
            }
            cache.totalCompleted(cache.totalCompleted() + 1);
            cache.totalEarned(cache.totalEarned() + paid.amount());
        }
        plugin.messages().send(player, "quest.reward-paid",
                "amount", economy.format(paid.amount()),
                "transaction", paid.transactionId());
        plugin.guiManager().playSound(player, "complete");
        plugin.guiManager().refresh(player);
    }

    private void onFailed(RewardTransaction failed, String response) {
        Player player = plugin.getServer().getPlayer(failed.playerUuid());
        plugin.getLogger().warning("Reward " + failed.transactionId() + " failed: " + response);
        if (player != null) {
            plugin.messages().send(player, "quest.reward-failed",
                    "transaction", failed.transactionId());
            plugin.guiManager().refresh(player);
        }
    }

    // ---------------------------------------------------------------- admin

    public CompletableFuture<RewardTransaction> reconcile(String transactionId, ReconcileAction action) {
        return repository.find(transactionId).thenCompose(found -> {
            if (found.isEmpty()) {
                return CompletableFuture.failedFuture(new IllegalArgumentException(
                        "No reward transaction with id " + transactionId));
            }
            RewardTransaction transaction = found.get();
            Instant now = Instant.now();
            switch (action) {
                case MARK_PAID -> {
                    RewardTransaction paid = transaction.transition(TransactionStatus.PAID,
                            append(transaction.providerResponse(), "manually confirmed as paid by admin"), now);
                    return repository.update(paid)
                            .thenCompose(ignored -> questRepository.updateHistoryRewardStatus(paid.questInstanceId(), "PAID"))
                            .thenCompose(ignored -> questRepository.updateStatus(paid.questInstanceId(), QuestStatus.REWARDED))
                            .thenApply(ignored -> {
                                applyPaid(paid);
                                return paid;
                            });
                }
                case MARK_FAILED -> {
                    RewardTransaction failed = transaction.transition(TransactionStatus.FAILED,
                            append(transaction.providerResponse(), "marked failed by admin"), now);
                    return repository.update(failed)
                            .thenCompose(ignored -> questRepository.updateHistoryRewardStatus(failed.questInstanceId(), "FAILED"))
                            .thenApply(ignored -> failed);
                }
                case RETRY -> {
                    RewardTransaction pending = transaction.transition(TransactionStatus.PENDING,
                            append(transaction.providerResponse(), "admin retry requested"), now);
                    return repository.update(pending).thenApply(ignored -> {
                        plugin.getServer().getScheduler().runTask(plugin, () -> attempt(pending));
                        return pending;
                    });
                }
                default -> throw new IllegalStateException("Unhandled action " + action);
            }
        });
    }

    public CompletableFuture<List<RewardTransaction>> transactionsFor(UUID playerUuid, int limit) {
        return repository.byPlayer(playerUuid, limit);
    }

    /** Transactions that need an admin: pending, mid-payment or ambiguous. */
    public CompletableFuture<List<RewardTransaction>> uncertainTransactions() {
        return repository.uncertain();
    }

    public CompletableFuture<Optional<RewardTransaction>> find(String transactionId) {
        return repository.find(transactionId);
    }

    private String append(String current, String addition) {
        return current == null || current.isBlank() ? addition : current + " | " + addition;
    }

    private void logFailure(String message, Throwable error) {
        plugin.getLogger().log(Level.SEVERE, message, com.quest.storage.DatabaseManager.unwrap(error));
    }
}
