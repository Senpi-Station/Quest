package com.quest.objective;

import com.quest.QuestPlugin;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;

import java.util.LinkedHashSet;
import java.util.Set;

/** Mining objectives: block breaks, ore groups, player-placed block protection. */
public final class MiningListener extends ObjectiveListener {

    public MiningListener(QuestPlugin plugin) {
        super(plugin);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (skip(player)) {
            return;
        }
        Material material = event.getBlock().getType();
        if (plugin.configManager().antiFarming().ignorePlacedBlocks()
                && plugin.placedBlockTracker().wasPlacedByPlayer(event.getBlock().getLocation())) {
            return;
        }
        Set<String> keys = new LinkedHashSet<>();
        keys.add(material.name());
        keys.addAll(TargetGroups.materialKeys(material));
        objectives.handle(player, ObjectiveType.MINE_BLOCK, keys, 1);
    }
}
