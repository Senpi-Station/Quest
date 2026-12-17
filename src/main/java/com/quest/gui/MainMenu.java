package com.quest.gui;

import com.quest.QuestPlugin;
import com.quest.config.GuiConfig;
import com.quest.player.PlayerQuestCache;
import com.quest.quest.QuestInstance;
import com.quest.quest.QuestPeriod;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.LinkedHashMap;
import java.util.Map;

/** Journal home: balance, counts, reset timers and links to every section. */
public final class MainMenu extends QuestMenu {

    public MainMenu(QuestPlugin plugin, GuiView view) {
        super(plugin, view);
    }

    @Override
    public String menuId() {
        return "main";
    }

    @Override
    public void render(Inventory inventory, Player player) {
        GuiConfig.Menu layout = layout();
        PlayerQuestCache cache = plugin.playerQuests().cache(player.getUniqueId());
        int dailyTotal = cache == null ? 0 : cache.quests(QuestPeriod.DAILY).size();
        int weeklyTotal = cache == null ? 0 : cache.quests(QuestPeriod.WEEKLY).size();
        int dailyOpen = cache == null ? 0 : countOpen(cache, QuestPeriod.DAILY);
        int weeklyOpen = cache == null ? 0 : countOpen(cache, QuestPeriod.WEEKLY);
        int completed = cache == null ? 0 : cache.totalCompleted();
        double earned = cache == null ? 0 : cache.totalEarned();

        Map<String, String> placeholders = new LinkedHashMap<>(titlePlaceholders(player));
        placeholders.put("daily", String.valueOf(dailyTotal));
        placeholders.put("weekly", String.valueOf(weeklyTotal));
        placeholders.put("daily-active", String.valueOf(dailyOpen));
        placeholders.put("weekly-active", String.valueOf(weeklyOpen));
        placeholders.put("completed", String.valueOf(completed));
        placeholders.put("earned", plugin.economyManager().format(earned));
        double progressSum = 0;
        int progressCount = 0;
        if (cache != null) {
            for (QuestInstance quest : cache.quests()) {
                if (quest.status().isOpen()) {
                    progressSum += quest.progressRatio();
                    progressCount++;
                }
            }
        }
        placeholders.put("progress", String.valueOf(progressCount == 0 ? 0
                : Math.round(progressSum * 100 / progressCount)));

        place(inventory, layout, "info", placeholders);
        placeAction(inventory, layout, "daily", "open-daily", placeholders);
        placeAction(inventory, layout, "weekly", "open-weekly", placeholders);
        placeAction(inventory, layout, "categories", "open-categories", placeholders);
        placeAction(inventory, layout, "chains", "open-chains", placeholders);
        placeAction(inventory, layout, "history", "open-history", placeholders);
        placeAction(inventory, layout, "stats", "open-stats", placeholders);
        placeAction(inventory, layout, "close", "close", placeholders);
        decorate(inventory, layout);
    }

    private int countOpen(PlayerQuestCache cache, QuestPeriod period) {
        int open = 0;
        for (QuestInstance quest : cache.quests(period)) {
            if (quest.status().isOpen()) {
                open++;
            }
        }
        return open;
    }
}
