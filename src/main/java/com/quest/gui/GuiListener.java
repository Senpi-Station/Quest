package com.quest.gui;

import com.quest.QuestPlugin;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Guards Quest inventories: every click, shift-click, number key, double click,
 * drop and drag is cancelled. Actions are read from persistent data, never names.
 */
public final class GuiListener implements Listener {

    private final QuestPlugin plugin;

    public GuiListener(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof QuestMenuHolder holder)) {
            return;
        }
        // Cancel everything while a Quest menu is open, including clicks in the
        // player inventory (shift-click, number-key swaps, double clicks, drops).
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        String action = plugin.guiItemFactory().action(clicked);
        if (action == null) {
            return;
        }
        GuiView view = holder.view();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            // Only act if the same menu is still open (the player may have closed it).
            if (player.isOnline()
                    && player.getOpenInventory().getTopInventory().getHolder() == holder) {
                plugin.guiManager().handleAction(player, action, view);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof QuestMenuHolder) {
            event.setCancelled(true);
        }
    }
}
