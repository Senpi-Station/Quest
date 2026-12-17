package com.quest.gui;

import com.quest.QuestPlugin;
import com.quest.config.GuiConfig;
import com.quest.player.PlayerQuestCache;
import com.quest.quest.QuestInstance;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.LinkedHashMap;
import java.util.Map;

/** Full details of one quest: objectives, progress, reward and status. */
public final class QuestDetailMenu extends QuestMenu {

    public QuestDetailMenu(QuestPlugin plugin, GuiView view) {
        super(plugin, view);
    }

    @Override
    public String menuId() {
        return "detail";
    }

    @Override
    public void render(Inventory inventory, Player player) {
        GuiConfig.Menu layout = layout();
        Map<String, String> placeholders = new LinkedHashMap<>(titlePlaceholders(player));
        PlayerQuestCache cache = plugin.playerQuests().cache(player.getUniqueId());
        QuestInstance quest = cache == null || view.questId() == null ? null : cache.quest(view.questId());
        if (quest != null && layout.detailSlot() >= 0) {
            inventory.setItem(layout.detailSlot(), plugin.guiItemFactory().questItem(quest));
        }
        placeAction(inventory, layout, "back", "back", placeholders);
        placeAction(inventory, layout, "close", "close", placeholders);
        decorate(inventory, layout);
    }
}
