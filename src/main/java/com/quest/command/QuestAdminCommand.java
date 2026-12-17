package com.quest.command;

import com.quest.QuestPlugin;
import com.quest.economy.RewardService;
import com.quest.economy.RewardTransaction;
import com.quest.quest.QuestPeriod;
import com.quest.util.MessageUtil;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** /quest admin ... */
public final class QuestAdminCommand {

    private static final List<String> SUBCOMMANDS = List.of(
            "reload", "info", "debug", "reset", "regenerate", "resetall",
            "transactions", "reconcile", "backup");

    private final QuestPlugin plugin;

    public QuestAdminCommand(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    public static List<String> subcommands() {
        return SUBCOMMANDS;
    }

    public boolean execute(CommandSender sender, String[] args) {
        if (!plugin.isEnabled()) {
            sender.sendMessage(MessageUtil.parse("&cQuest is not enabled - check the server log for configuration errors."));
            return true;
        }
        if (!sender.hasPermission("quest.admin")) {
            plugin.messages().send(sender, "no-permission");
            return true;
        }
        if (args.length == 0) {
            sendUsage(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> reload(sender);
            case "info" -> info(sender, args);
            case "debug" -> debug(sender);
            case "reset" -> reset(sender, args, false);
            case "regenerate" -> reset(sender, args, true);
            case "resetall" -> resetAll(sender);
            case "transactions" -> transactions(sender, args);
            case "reconcile" -> reconcile(sender, args);
            case "backup" -> backup(sender);
            default -> sendUsage(sender);
        }
        return true;
    }

    private void reload(CommandSender sender) {
        if (!require(sender, "quest.admin.reload")) {
            return;
        }
        try {
            plugin.reloadAll();
            plugin.messages().send(sender, "admin.reloaded");
        } catch (Exception exception) {
            plugin.messages().send(sender, "admin.reload-failed", "error", String.valueOf(exception.getMessage()));
        }
    }

    private void info(CommandSender sender, String[] args) {
        if (!require(sender, "quest.admin.info")) {
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(MessageUtil.parse("&8&m-----&r &6Quest &8&m-----"));
            sender.sendMessage(MessageUtil.parse("&7Version: &f" + plugin.getPluginMeta().getVersion()));
            sender.sendMessage(MessageUtil.parse("&7Templates: &f" + plugin.questTemplates().size()
                    + "&7, chains: &f" + plugin.chainManager().chains().size()));
            sender.sendMessage(MessageUtil.parse("&7Economy: &f" + plugin.economyManager().providerName()
                    + (plugin.economyManager().isAvailable() ? "" : " &c(unavailable)")));
            sender.sendMessage(MessageUtil.parse("&7Timezone: &f" + plugin.cycleService().zone()));
            sender.sendMessage(MessageUtil.parse("&7Debug: &f" + plugin.debug()));
            return;
        }
        resolve(args[1]).thenCompose(found -> {
            if (found.isEmpty()) {
                mainThread(() -> plugin.messages().send(sender, "admin.unknown-player", "player", args[1]));
                return CompletableFuture.completedFuture(null);
            }
            UUID uuid = found.get();
            Instant now = Instant.now();
            CompletableFuture<Integer> daily = plugin.questRepository()
                    .countOpen(uuid, QuestPeriod.DAILY, plugin.cycleService().daily(now).id());
            CompletableFuture<Integer> weekly = plugin.questRepository()
                    .countOpen(uuid, QuestPeriod.WEEKLY, plugin.cycleService().weekly(now).id());
            CompletableFuture<Integer> history = plugin.questRepository().historyCount(uuid);
            CompletableFuture<java.util.List<com.quest.chains.QuestChainProgress>> chains =
                    plugin.chainRepository().loadAll(uuid);
            return CompletableFuture.allOf(daily, weekly, history, chains).thenRun(() -> mainThread(() -> {
                sender.sendMessage(MessageUtil.parse("&8&m-----&r &6Quest: &f" + args[1] + " &8&m-----"));
                sender.sendMessage(MessageUtil.parse("&7UUID: &f" + uuid));
                sender.sendMessage(MessageUtil.parse("&7Daily active: &f" + daily.join()
                        + "&7, weekly active: &f" + weekly.join()));
                sender.sendMessage(MessageUtil.parse("&7Completed (history): &f" + history.join()));
                sender.sendMessage(MessageUtil.parse("&7Chains: &f" + chains.join().size()));
                sender.sendMessage(MessageUtil.parse("&7Balance: &a"
                        + plugin.economyManager().format(plugin.economyManager().balance(uuid))));
            }));
        }).exceptionally(error -> {
            log(error);
            return null;
        });
    }

    private void debug(CommandSender sender) {
        if (!require(sender, "quest.admin.debug")) {
            return;
        }
        boolean debug = plugin.toggleDebug();
        plugin.messages().send(sender, "admin.debug-toggled", "state", String.valueOf(debug));
        sender.sendMessage(MessageUtil.parse("&7Templates: &f" + plugin.questTemplates().size()
                + " &7Chains: &f" + plugin.chainManager().chains().size()
                + " &7Placed blocks: &f" + plugin.placedBlockTracker().size()
                + " &7Economy: &f" + plugin.economyManager().providerName()));
    }

    private void reset(CommandSender sender, String[] args, boolean regenerate) {
        if (!require(sender, regenerate ? "quest.admin.regenerate" : "quest.admin.reset")) {
            return;
        }
        if (args.length < 2) {
            plugin.messages().send(sender, "admin.usage-reset");
            return;
        }
        resolve(args[1]).thenAccept(found -> {
            if (found.isEmpty()) {
                mainThread(() -> plugin.messages().send(sender, "admin.unknown-player", "player", args[1]));
                return;
            }
            plugin.playerQuests().reset(found.get(), regenerate);
            mainThread(() -> plugin.messages().send(sender,
                    regenerate ? "admin.regenerate-done" : "admin.reset-done", "player", args[1]));
        }).exceptionally(error -> {
            log(error);
            return null;
        });
    }

    private void resetAll(CommandSender sender) {
        if (!require(sender, "quest.admin.resetall")) {
            return;
        }
        plugin.playerRepository().allUuids().thenAccept(uuids -> {
            for (UUID uuid : uuids) {
                plugin.playerQuests().reset(uuid, false);
            }
            mainThread(() -> plugin.messages().send(sender, "admin.resetall-done",
                    "count", String.valueOf(uuids.size())));
        }).exceptionally(error -> {
            log(error);
            return null;
        });
    }

    private void transactions(CommandSender sender, String[] args) {
        if (!require(sender, "quest.admin.transactions")) {
            return;
        }
        if (args.length < 2) {
            // No player given: list everything that needs attention.
            plugin.rewardService().uncertainTransactions().thenAccept(list -> mainThread(() -> {
                if (list.isEmpty()) {
                    plugin.messages().send(sender, "admin.transactions-none-uncertain");
                    return;
                }
                plugin.messages().send(sender, "admin.transactions-uncertain-header",
                        "count", String.valueOf(list.size()));
                for (RewardTransaction transaction : list) {
                    printTransactionLine(sender, transaction);
                }
                plugin.messages().send(sender, "admin.reconcile-usage");
            })).exceptionally(error -> {
                log(error);
                return null;
            });
            return;
        }
        resolve(args[1]).thenCompose(found -> {
            if (found.isEmpty()) {
                mainThread(() -> plugin.messages().send(sender, "admin.unknown-player", "player", args[1]));
                return CompletableFuture.completedFuture(List.<RewardTransaction>of());
            }
            return plugin.rewardService().transactionsFor(found.get(), 10);
        }).thenAccept(list -> mainThread(() -> {
            if (list.isEmpty()) {
                plugin.messages().send(sender, "admin.transactions-empty", "player", args[1]);
                return;
            }
            plugin.messages().send(sender, "admin.transactions-header", "player", args[1]);
            for (RewardTransaction transaction : list) {
                printTransactionLine(sender, transaction);
            }
        })).exceptionally(error -> {
            log(error);
            return null;
        });
    }

    private void printTransactionLine(CommandSender sender, RewardTransaction transaction) {
        sender.sendMessage(MessageUtil.parse("&8- &f" + transaction.transactionId()
                + " &7" + transaction.status()
                + " &a" + plugin.economyManager().format(transaction.amount())
                + " &8(" + transaction.questInstanceId() + ")"));
    }

    private void reconcile(CommandSender sender, String[] args) {
        if (!require(sender, "quest.admin.reconcile")) {
            return;
        }
        if (args.length < 2) {
            plugin.messages().send(sender, "admin.usage-reconcile");
            return;
        }
        String transactionId = args[1];
        RewardService.ReconcileAction action = null;
        if (args.length >= 3) {
            action = switch (args[2].toLowerCase(Locale.ROOT)) {
                case "mark-paid" -> RewardService.ReconcileAction.MARK_PAID;
                case "retry" -> RewardService.ReconcileAction.RETRY;
                case "mark-failed" -> RewardService.ReconcileAction.MARK_FAILED;
                default -> null;
            };
        }
        if (action == null) {
            plugin.rewardService().find(transactionId).thenAccept(found -> mainThread(() -> {
                if (found.isEmpty()) {
                    plugin.messages().send(sender, "admin.transaction-unknown", "transaction", transactionId);
                    return;
                }
                printTransaction(sender, found.get());
                plugin.messages().send(sender, "admin.reconcile-usage");
            })).exceptionally(error -> {
                log(error);
                return null;
            });
            return;
        }
        RewardService.ReconcileAction finalAction = action;
        plugin.rewardService().reconcile(transactionId, action)
                .thenAccept(transaction -> mainThread(() -> plugin.messages().send(sender,
                        "admin.reconcile-done", "transaction", transaction.transactionId(),
                        "status", transaction.status().name(),
                        "action", finalAction.name())))
                .exceptionally(error -> {
                    mainThread(() -> plugin.messages().send(sender, "admin.reconcile-failed",
                            "error", String.valueOf(com.quest.storage.DatabaseManager.unwrap(error).getMessage())));
                    return null;
                });
    }

    private void printTransaction(CommandSender sender, RewardTransaction transaction) {
        sender.sendMessage(MessageUtil.parse("&8&m-----&r &6Reward transaction &8&m-----"));
        sender.sendMessage(MessageUtil.parse("&7Id: &f" + transaction.transactionId()));
        sender.sendMessage(MessageUtil.parse("&7Player: &f" + transaction.playerUuid()));
        sender.sendMessage(MessageUtil.parse("&7Quest instance: &f" + transaction.questInstanceId()));
        sender.sendMessage(MessageUtil.parse("&7Amount: &a" + plugin.economyManager().format(transaction.amount())
                + " &7Status: &f" + transaction.status()));
        sender.sendMessage(MessageUtil.parse("&7Created: &f" + transaction.createdAt()
                + " &7Updated: &f" + transaction.updatedAt()));
        sender.sendMessage(MessageUtil.parse("&7Provider response: &f" + transaction.providerResponse()));
    }

    private void backup(CommandSender sender) {
        if (!require(sender, "quest.admin.backup")) {
            return;
        }
        plugin.backupService().backupNow()
                .thenCompose(path -> plugin.backupService()
                        .prune(plugin.configManager().database().backupKeep())
                        .thenApply(deleted -> path))
                .thenAccept(path -> mainThread(() -> plugin.messages().send(sender, "admin.backup-done",
                        "file", path.getFileName().toString())))
                .exceptionally(error -> {
                    mainThread(() -> plugin.messages().send(sender, "admin.backup-failed",
                            "error", String.valueOf(com.quest.storage.DatabaseManager.unwrap(error).getMessage())));
                    return null;
                });
    }

    // ---------------------------------------------------------------- helpers

    private boolean require(CommandSender sender, String permission) {
        if (!sender.hasPermission(permission)) {
            plugin.messages().send(sender, "no-permission");
            return false;
        }
        return true;
    }

    private CompletableFuture<Optional<UUID>> resolve(String name) {
        Player online = plugin.getServer().getPlayerExact(name);
        if (online != null) {
            return CompletableFuture.completedFuture(Optional.of(online.getUniqueId()));
        }
        return plugin.playerRepository().findUuidByName(name);
    }

    private void mainThread(Runnable runnable) {
        plugin.getServer().getScheduler().runTask(plugin, runnable);
    }

    private void log(Throwable error) {
        plugin.getLogger().severe(String.valueOf(com.quest.storage.DatabaseManager.unwrap(error)));
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(MessageUtil.parse("&6Quest admin: &f/quest admin <"
                + String.join("|", SUBCOMMANDS) + ">"));
        sender.sendMessage(MessageUtil.parse("&7Also available as &f/quests admin ..."));
    }
}
