package com.quest.objective;

import com.quest.QuestPlugin;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.inventory.ItemStack;

/** Gathering objectives: picked up items and drops. */
public final class GatheringListener extends ObjectiveListener {

    public GatheringListener(QuestPlugin plugin) {
        super(plugin);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player) || skip(player)) {
            return;
        }
        ItemStack stack = event.getItem().getItemStack();
        objectives.handle(player, ObjectiveType.COLLECT_ITEM, stack.getType().name(), stack.getAmount());
    }
}
