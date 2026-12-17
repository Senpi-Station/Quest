package com.quest.gui;

import com.quest.QuestPlugin;
import com.quest.config.GuiConfig;
import com.quest.quest.QuestPeriod;
import com.quest.util.MessageUtil;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;

/** Base class for every Quest inventory menu. */
public abstract class QuestMenu {

    protected final QuestPlugin plugin;
    protected final GuiView view;

    protected QuestMenu(QuestPlugin plugin, GuiView view) {
        this.plugin = plugin;
        this.view = view;
    }

    public abstract String menuId();

    public abstract void render(Inventory inventory, Player player);

    public GuiConfig.Menu layout() {
        return plugin.guiConfig().menu(menuId());
    }

    /** Builds the inventory and opens it. Main thread only. */
    public void open(Player player) {
        GuiConfig.Menu layout = layout();
        QuestMenuHolder holder = new QuestMenuHolder(view);
        Inventory inventory = Bukkit.createInventory(holder, layout.size(),
                MessageUtil.parse(MessageUtil.replace(layout.title(), titlePlaceholders(player))));
        holder.inventory(inventory);
        render(inventory, player);
        player.openInventory(inventory);
    }

    protected Map<String, String> titlePlaceholders(Player player) {
        Map<String, String> placeholders = new LinkedHashMap<>(plugin.guiItemFactory().basePlaceholders(player));
        placeholders.put("period", view.period() == null ? ""
                : view.period() == QuestPeriod.DAILY ? "Daily" : "Weekly");
        placeholders.put("category", view.category() == null ? "All" : view.category().displayName());
        placeholders.put("page", String.valueOf(view.page() + 1));
        return placeholders;
    }

    /** Fills every still-empty slot with the configured border item. */
    protected void decorate(Inventory inventory, GuiConfig.Menu layout) {
        if (!layout.border()) {
            return;
        }
        ItemStack filler = plugin.guiItemFactory().filler(layout.borderMaterial());
        for (int slot = 0; slot < layout.size(); slot++) {
            if (inventory.getItem(slot) == null) {
                inventory.setItem(slot, filler);
            }
        }
    }

    protected void place(Inventory inventory, GuiConfig.Menu layout, String key, Map<String, String> placeholders) {
        GuiConfig.Button button = layout.button(key);
        if (button != null) {
            inventory.setItem(button.slot(), plugin.guiItemFactory().button(button, placeholders));
        }
    }

    protected void placeAction(Inventory inventory, GuiConfig.Menu layout, String key, String action,
                               Map<String, String> placeholders, boolean glow) {
        GuiConfig.Button button = layout.button(key);
        if (button != null) {
            inventory.setItem(button.slot(),
                    plugin.guiItemFactory().actionButton(button, placeholders, action, glow));
        }
    }

    protected void placeAction(Inventory inventory, GuiConfig.Menu layout, String key, String action,
                               Map<String, String> placeholders) {
        placeAction(inventory, layout, key, action, placeholders, false);
    }
}
