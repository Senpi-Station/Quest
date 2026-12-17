package com.quest.objective;

import com.quest.QuestPlugin;

import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.inventory.ItemStack;

/** Farming objectives: harvest, breed, collect farm products. */
public final class FarmingListener extends ObjectiveListener {

    public FarmingListener(QuestPlugin plugin) {
        super(plugin);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent event) {
        if (!(event.getBreeder() instanceof Player player) || skip(player)) {
            return;
        }
        objectives.handle(player, ObjectiveType.BREED_ANIMAL, event.getEntity().getType().name(), 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHarvest(PlayerHarvestBlockEvent event) {
        Player player = event.getPlayer();
        if (skip(player)) {
            return;
        }
        int amount = 0;
        for (ItemStack item : event.getItemsHarvested()) {
            amount += item.getAmount();
        }
        objectives.handle(player, ObjectiveType.HARVEST_CROP,
                event.getHarvestedBlock().getType().name(), Math.max(1, amount));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCropBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!(block.getBlockData() instanceof Ageable ageable)) {
            return;
        }
        Player player = event.getPlayer();
        if (skip(player)) {
            return;
        }
        if (plugin.configManager().antiFarming().requireFullyGrownCrops()
                && ageable.getAge() < ageable.getMaximumAge()) {
            return;
        }
        objectives.handle(player, ObjectiveType.HARVEST_CROP, block.getType().name(), 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player) || skip(player)) {
            return;
        }
        ItemStack stack = event.getItem().getItemStack();
        objectives.handle(player, ObjectiveType.COLLECT_FARM_PRODUCT, stack.getType().name(), stack.getAmount());
    }
}
