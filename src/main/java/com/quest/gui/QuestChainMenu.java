package com.quest.gui;

import com.quest.QuestPlugin;
import com.quest.chains.QuestChain;
import com.quest.chains.QuestChainProgress;
import com.quest.config.GuiConfig;
import com.quest.player.PlayerQuestCache;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** All quest chains with per-player stage progress; click starts or continues one. */
public final class QuestChainMenu extends QuestMenu {

    public QuestChainMenu(QuestPlugin plugin, GuiView view) {
        super(plugin, view);
    }

    @Override
    public String menuId() {
        return "chains";
    }

    @Override
    public void render(Inventory inventory, Player player) {
        GuiConfig.Menu layout = layout();
        PlayerQuestCache cache = plugin.playerQuests().cache(player.getUniqueId());
        Map<String, String> placeholders = new LinkedHashMap<>(titlePlaceholders(player));

        List<QuestChain> chains = plugin.chainManager().chains().values().stream()
                .sorted(Comparator.comparingInt((QuestChain chain) -> rank(chain, cache))
                        .thenComparing(QuestChain::name))
                .toList();
        List<Integer> slots = layout.itemSlots();
        int perPage = Math.max(1, slots.size());
        int pages = Math.max(1, (int) Math.ceil(chains.size() / (double) perPage));
        int page = Math.min(Math.max(0, view.page()), pages - 1);
        for (int i = 0; i < perPage; i++) {
            int index = page * perPage + i;
            if (index >= chains.size()) {
                break;
            }
            QuestChain chain = chains.get(index);
            QuestChainProgress progress = cache == null ? null : cache.chain(chain.id());
            inventory.setItem(slots.get(i), plugin.guiItemFactory().chainItem(chain, progress));
        }
        placeholders.put("page", String.valueOf(page + 1));
        placeholders.put("pages", String.valueOf(pages));
        if (page > 0) {
            placeAction(inventory, layout, "prev", "prev", placeholders);
        }
        if (page < pages - 1) {
            placeAction(inventory, layout, "next", "next", placeholders);
        }
        placeAction(inventory, layout, "back", "back", placeholders);
        placeAction(inventory, layout, "close", "close", placeholders);
        decorate(inventory, layout);
    }

    private int rank(QuestChain chain, PlayerQuestCache cache) {
        QuestChainProgress progress = cache == null ? null : cache.chain(chain.id());
        if (progress == null) {
            return 1;
        }
        return progress.status() == QuestChainProgress.ChainStatus.COMPLETED ? 2 : 0;
    }
}
