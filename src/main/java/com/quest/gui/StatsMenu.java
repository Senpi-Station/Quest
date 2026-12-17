package com.quest.gui;

import com.quest.QuestPlugin;
import com.quest.config.GuiConfig;
import com.quest.storage.QuestRepository;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.LinkedHashMap;
import java.util.Map;

/** Lifetime statistics for one player. */
public final class StatsMenu extends QuestMenu {

    private final QuestRepository.PlayerStats stats;
    private final int chainsCompleted;

    public StatsMenu(QuestPlugin plugin, GuiView view, QuestRepository.PlayerStats stats, int chainsCompleted) {
        super(plugin, view);
        this.stats = stats;
        this.chainsCompleted = chainsCompleted;
    }

    @Override
    public String menuId() {
        return "stats";
    }

    @Override
    public void render(Inventory inventory, Player player) {
        GuiConfig.Menu layout = layout();
        Map<String, String> placeholders = new LinkedHashMap<>(titlePlaceholders(player));
        if (layout.statsSlot() >= 0) {
            var cache = plugin.playerQuests().cache(player.getUniqueId());
            int activeDaily = 0;
            int activeWeekly = 0;
            if (cache != null) {
                for (var quest : cache.quests()) {
                    if (!quest.status().isOpen()) {
                        continue;
                    }
                    if (quest.period() == com.quest.quest.QuestPeriod.DAILY) {
                        activeDaily++;
                    } else if (quest.period() == com.quest.quest.QuestPeriod.WEEKLY) {
                        activeWeekly++;
                    }
                }
            }
            inventory.setItem(layout.statsSlot(), plugin.guiItemFactory().statsItem(stats, chainsCompleted,
                    plugin.economyManager().balance(player.getUniqueId()), activeDaily, activeWeekly, player));
        }
        placeAction(inventory, layout, "back", "back", placeholders);
        placeAction(inventory, layout, "close", "close", placeholders);
        decorate(inventory, layout);
    }
}
