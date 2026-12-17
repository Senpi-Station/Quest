package com.quest.gui;

import com.quest.QuestPlugin;
import com.quest.chains.QuestChain;
import com.quest.chains.QuestChainProgress;
import com.quest.quest.QuestCategory;
import com.quest.quest.QuestPeriod;
import com.quest.storage.QuestRepository;

import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/** Opens menus, dispatches clicks and refreshes open menus in place. */
public final class GuiManager {

    private record HistoryData(int total, List<QuestRepository.HistoryEntry> entries) {
    }

    private final QuestPlugin plugin;

    public GuiManager(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    public void openMain(Player player) {
        new MainMenu(plugin, GuiView.main()).open(player);
    }

    public void openList(Player player, QuestPeriod period, QuestCategory category, int page) {
        GuiView view = new GuiView(period == QuestPeriod.WEEKLY ? "weekly" : "daily", period, category,
                null, Math.max(0, page));
        new QuestListMenu(plugin, view).open(player);
    }

    public void openCategories(Player player) {
        new CategoryMenu(plugin, new GuiView("categories", null, null, null, 0)).open(player);
    }

    public void openChains(Player player) {
        openChains(player, 0);
    }

    public void openChains(Player player, int page) {
        new QuestChainMenu(plugin, new GuiView("chains", null, null, null, Math.max(0, page))).open(player);
    }

    public void openChainDetail(Player player, String chainId) {
        QuestChain chain = plugin.chainManager().chain(chainId);
        if (chain == null) {
            return;
        }
        var cache = plugin.playerQuests().cache(player.getUniqueId());
        QuestChainProgress progress = cache == null ? null : cache.chain(chainId);
        new ChainDetailMenu(plugin, new GuiView("chain-detail", null, null, null, 0), chain, progress)
                .open(player);
    }

    public void openDetail(Player player, UUID questId) {
        openDetail(player, questId, null);
    }

    public void openDetail(Player player, UUID questId, GuiView origin) {
        var cache = plugin.playerQuests().cache(player.getUniqueId());
        if (cache == null || cache.quest(questId) == null) {
            plugin.messages().send(player, "quest.not-found");
            playSound(player, "error");
            return;
        }
        GuiView detailView = new GuiView("detail",
                origin == null ? null : origin.period(),
                origin == null ? null : origin.category(),
                questId,
                origin == null ? 0 : origin.page());
        new QuestDetailMenu(plugin, detailView).open(player);
    }

    public void openHistory(Player player, int page) {
        int pageSize = Math.max(1, plugin.guiConfig().menu("history").itemSlots().size());
        int safePage = Math.max(0, page);
        UUID uuid = player.getUniqueId();
        plugin.questRepository().historyCount(uuid)
                .thenCombine(plugin.questRepository().history(uuid, safePage * pageSize, pageSize),
                        HistoryData::new)
                .thenAccept(data -> plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    new QuestHistoryMenu(plugin, new GuiView("history", null, null, null, safePage),
                            data.entries(), data.total()).open(player);
                }))
                .exceptionally(error -> {
                    plugin.getLogger().log(Level.SEVERE, "Could not load quest history for " + player.getName(),
                            com.quest.storage.DatabaseManager.unwrap(error));
                    return null;
                });
    }

    public void openStats(Player player) {
        UUID uuid = player.getUniqueId();
        plugin.questRepository().stats(uuid).thenAccept(stats ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    var cache = plugin.playerQuests().cache(uuid);
                    int chainsCompleted = 0;
                    if (cache != null) {
                        for (var progress : cache.chains().values()) {
                            if (progress.status() == com.quest.chains.QuestChainProgress.ChainStatus.COMPLETED) {
                                chainsCompleted++;
                            }
                        }
                    }
                    new StatsMenu(plugin, new GuiView("stats", null, null, null, 0), stats, chainsCompleted)
                            .open(player);
                })).exceptionally(error -> {
                    plugin.getLogger().log(Level.SEVERE, "Could not load statistics for " + player.getName(),
                            com.quest.storage.DatabaseManager.unwrap(error));
                    return null;
                });
    }

    // --------------------------------------------------------------- actions

    public void handleAction(Player player, String action, GuiView view) {
        if (action == null) {
            return;
        }
        playSound(player, "click");
        switch (action) {
            case "open-daily" -> openList(player, QuestPeriod.DAILY, null, 0);
            case "open-weekly" -> openList(player, QuestPeriod.WEEKLY, null, 0);
            case "open-categories" -> openCategories(player);
            case "open-chains" -> openChains(player);
            case "open-history" -> openHistory(player, 0);
            case "open-stats" -> openStats(player);
            case "period-daily" -> openList(player, QuestPeriod.DAILY, view.category(), 0);
            case "period-weekly" -> openList(player, QuestPeriod.WEEKLY, view.category(), 0);
            case "close" -> player.closeInventory();
            case "back" -> {
                if (view.menuId().equals("detail") && view.period() != null) {
                    openList(player, view.period(), view.category(), view.page());
                } else {
                    openMain(player);
                }
            }
            case "prev" -> page(player, view, -1);
            case "next" -> page(player, view, 1);
            default -> handlePrefixed(player, action, view);
        }
    }

    private void page(Player player, GuiView view, int delta) {
        int target = Math.max(0, view.page() + delta);
        if (view.menuId().equals("history")) {
            openHistory(player, target);
        } else if (view.menuId().equals("daily") || view.menuId().equals("weekly")) {
            openList(player, view.period(), view.category(), target);
        } else if (view.menuId().equals("chains")) {
            openChains(player, target);
        }
    }

    private void handlePrefixed(Player player, String action, GuiView view) {
        if (action.startsWith("quest:")) {
            try {
                openDetail(player, UUID.fromString(action.substring("quest:".length())), view);
            } catch (IllegalArgumentException ignored) {
                // malformed action; do nothing
            }
        } else if (action.startsWith("category:")) {
            try {
                QuestCategory category = QuestCategory.valueOf(action.substring("category:".length()));
                openList(player, view.period() == null ? QuestPeriod.DAILY : view.period(), category, 0);
            } catch (IllegalArgumentException ignored) {
                // malformed action
            }
        } else if (action.startsWith("chain-view:")) {
            openChainDetail(player, action.substring("chain-view:".length()));
        } else if (action.startsWith("chain-start:")) {
            String chainId = action.substring("chain-start:".length());
            plugin.chainManager().start(player, chainId);
            openChainDetail(player, chainId);
        }
    }

    // --------------------------------------------------------------- refresh

    /** Re-renders the open menu in place, if it is a data-driven Quest menu. */
    public void refresh(Player player) {
        if (player == null || !player.isOnline() || !plugin.configManager().gui().enabled()) {
            return;
        }
        Inventory top = player.getOpenInventory().getTopInventory();
        if (!(top.getHolder() instanceof QuestMenuHolder holder)) {
            return;
        }
        GuiView view = holder.view();
        if (view.menuId().equals("history") || view.menuId().equals("stats")) {
            return;
        }
        if (plugin.playerQuests().cache(player.getUniqueId()) == null) {
            return;
        }
        QuestMenu menu = menuFor(view);
        if (menu == null) {
            return;
        }
        top.clear();
        menu.render(top, player);
    }

    private QuestMenu menuFor(GuiView view) {
        return switch (view.menuId()) {
            case "main" -> new MainMenu(plugin, view);
            case "daily", "weekly" -> new QuestListMenu(plugin, view);
            case "categories" -> new CategoryMenu(plugin, view);
            case "detail" -> new QuestDetailMenu(plugin, view);
            case "chains" -> new QuestChainMenu(plugin, view);
            default -> null;
        };
    }

    public void playSound(Player player, String key) {
        Sound sound = plugin.guiConfig().sound(key);
        if (sound != null) {
            player.playSound(player.getLocation(), sound, 1f, 1f);
        }
    }
}
