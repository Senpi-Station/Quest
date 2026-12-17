package com.quest.gui;

import com.quest.QuestPlugin;
import com.quest.config.GuiConfig;
import com.quest.storage.QuestRepository;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Paginated quest history loaded from SQLite. */
public final class QuestHistoryMenu extends QuestMenu {

    private final List<QuestRepository.HistoryEntry> entries;
    private final int total;

    public QuestHistoryMenu(QuestPlugin plugin, GuiView view, List<QuestRepository.HistoryEntry> entries, int total) {
        super(plugin, view);
        this.entries = entries;
        this.total = total;
    }

    @Override
    public String menuId() {
        return "history";
    }

    @Override
    public void render(Inventory inventory, Player player) {
        GuiConfig.Menu layout = layout();
        List<Integer> slots = layout.itemSlots();
        for (int i = 0; i < entries.size() && i < slots.size(); i++) {
            inventory.setItem(slots.get(i), plugin.guiItemFactory().historyItem(entries.get(i)));
        }
        int perPage = Math.max(1, slots.size());
        int pages = Math.max(1, (int) Math.ceil(total / (double) perPage));
        Map<String, String> placeholders = new LinkedHashMap<>(titlePlaceholders(player));
        placeholders.put("pages", String.valueOf(pages));
        if (view.page() > 0) {
            placeAction(inventory, layout, "prev", "prev", placeholders);
        }
        if (view.page() + 1 < pages) {
            placeAction(inventory, layout, "next", "next", placeholders);
        }
        placeAction(inventory, layout, "back", "back", placeholders);
        placeAction(inventory, layout, "close", "close", placeholders);
        decorate(inventory, layout);
    }
}
