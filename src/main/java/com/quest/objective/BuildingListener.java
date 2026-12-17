package com.quest.objective;

import com.quest.QuestPlugin;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockPlaceEvent;

/** Building objectives: placed blocks. Placement is also recorded for mining anti-exploit. */
public final class BuildingListener extends ObjectiveListener {

    public BuildingListener(QuestPlugin plugin) {
        super(plugin);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        // Track creative placements too: a creative-placed block must never count as mined.
        plugin.placedBlockTracker().record(player.getUniqueId(), event.getBlock().getLocation());
        if (skip(player)) {
            return;
        }
        objectives.handle(player, ObjectiveType.PLACE_BLOCK, event.getBlockPlaced().getType().name(), 1);
    }
}
