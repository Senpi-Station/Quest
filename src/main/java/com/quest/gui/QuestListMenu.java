package com.quest.gui;

import com.quest.QuestPlugin;
import com.quest.config.GuiConfig;
import com.quest.player.PlayerQuestCache;
import com.quest.quest.QuestCategory;
import com.quest.quest.QuestInstance;
import com.quest.quest.QuestPeriod;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Paginated daily/weekly quest list, optionally filtered by category. */
public final class QuestListMenu extends QuestMenu {

    public QuestListMenu(QuestPlugin plugin, GuiView view) {
        super(plugin, view);
    }

    @Override
    public String menuId() {
        return view.period() == QuestPeriod.WEEKLY ? "weekly" : "daily";
    }

    @Override
    public void render(Inventory inventory, Player player) {
        GuiConfig.Menu layout = layout();
        PlayerQuestCache cache = plugin.playerQuests().cache(player.getUniqueId());
        Map<String, String> placeholders = new LinkedHashMap<>(titlePlaceholders(player));
        if (cache != null) {
            List<QuestInstance> quests = cache.quests(view.period()).stream()
                    .filter(quest -> view.category() == null || quest.category() == view.category())
                    .sorted(Comparator.comparing((QuestInstance quest) -> quest.status())
                            .thenComparing(QuestInstance::questName))
                    .toList();
            List<Integer> slots = layout.itemSlots();
            int perPage = Math.max(1, slots.size());
            int pages = Math.max(1, (int) Math.ceil(quests.size() / (double) perPage));
            int page = Math.min(Math.max(0, view.page()), pages - 1);
            for (int i = 0; i < perPage; i++) {
                int index = page * perPage + i;
                if (index >= quests.size()) {
                    break;
                }
                inventory.setItem(slots.get(i), plugin.guiItemFactory().questItem(quests.get(index)));
            }
            placeholders.put("page", String.valueOf(page + 1));
            placeholders.put("pages", String.valueOf(pages));
            if (page > 0) {
                placeAction(inventory, layout, "prev", "prev", placeholders);
            }
            if (page < pages - 1) {
                placeAction(inventory, layout, "next", "next", placeholders);
            }
        }
        placeAction(inventory, layout, "daily-tab", "period-daily", placeholders,
                view.period() == QuestPeriod.DAILY);
        placeAction(inventory, layout, "weekly-tab", "period-weekly", placeholders,
                view.period() == QuestPeriod.WEEKLY);
        placeAction(inventory, layout, "back", "back", placeholders);
        placeAction(inventory, layout, "close", "close", placeholders);
        decorate(inventory, layout);
    }
}
