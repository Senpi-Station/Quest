package com.quest.objective;

import com.quest.QuestPlugin;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;

/**
 * Crafting objectives. Shift-click crafts are approximated from the matrix:
 * the server fires one event for the whole batch, so the smallest ingredient
 * stack (capped by the result stack size) is the number of crafts performed.
 */
public final class CraftingListener extends ObjectiveListener {

    public CraftingListener(QuestPlugin plugin) {
        super(plugin);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || skip(player)) {
            return;
        }
        ItemStack result = event.getRecipe().getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }
        int crafts = 1;
        if (event.isShiftClick() && event.getInventory() instanceof CraftingInventory crafting) {
            int smallest = Integer.MAX_VALUE;
            for (ItemStack ingredient : crafting.getMatrix()) {
                if (ingredient != null && !ingredient.getType().isAir()) {
                    smallest = Math.min(smallest, ingredient.getAmount());
                }
            }
            if (smallest != Integer.MAX_VALUE) {
                int perCraft = Math.max(1, result.getAmount());
                crafts = Math.max(1, Math.min(smallest, result.getMaxStackSize() / perCraft));
            }
        }
        objectives.handle(player, ObjectiveType.CRAFT_ITEM, result.getType().name(),
                (double) result.getAmount() * crafts);
    }
}
