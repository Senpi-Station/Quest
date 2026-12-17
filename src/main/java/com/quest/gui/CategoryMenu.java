package com.quest.gui;

import com.quest.QuestPlugin;
import com.quest.config.GuiConfig;
import com.quest.player.PlayerQuestCache;
import com.quest.quest.QuestCategory;
import com.quest.quest.QuestInstance;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.LinkedHashMap;
import java.util.Map;

/** Eight category icons with the player's active quest count per category. */
public final class CategoryMenu extends QuestMenu {

    public CategoryMenu(QuestPlugin plugin, GuiView view) {
        super(plugin, view);
    }

    @Override
    public String menuId() {
        return "categories";
    }

    @Override
    public void render(Inventory inventory, Player player) {
        GuiConfig.Menu layout = layout();
        PlayerQuestCache cache = plugin.playerQuests().cache(player.getUniqueId());
        Map<String, String> placeholders = new LinkedHashMap<>(titlePlaceholders(player));
        for (Map.Entry<QuestCategory, Integer> entry : layout.categorySlots().entrySet()) {
            QuestCategory category = entry.getKey();
            int active = 0;
            if (cache != null) {
                for (QuestInstance quest : cache.quests()) {
                    if (quest.category() == category && quest.status().isOpen()) {
                        active++;
                    }
                }
            }
            inventory.setItem(entry.getValue(), plugin.guiItemFactory().categoryItem(category, active));
        }
        placeAction(inventory, layout, "back", "back", placeholders);
        placeAction(inventory, layout, "close", "close", placeholders);
        decorate(inventory, layout);
    }
}
