package com.quest.objective;

import com.quest.QuestPlugin;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Exploration objectives: distance travelled, biome discovery, world visits.
 * Distance is accumulated until a whole block is reached; biome/world checks only
 * run when the player enters a different block, so the per-move cost stays tiny.
 */
public final class ExplorationListener extends ObjectiveListener {

    private record BlockPos(UUID world, int x, int y, int z) {
        static BlockPos of(Location location) {
            return new BlockPos(location.getWorld().getUID(),
                    location.getBlockX(), location.getBlockY(), location.getBlockZ());
        }
    }

    private final Map<UUID, Double> travel = new HashMap<>();
    private final Map<UUID, BlockPos> lastPos = new HashMap<>();

    public ExplorationListener(QuestPlugin plugin) {
        super(plugin);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (skip(player)) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        if (from.getWorld() == to.getWorld()) {
            double dx = to.getX() - from.getX();
            double dy = to.getY() - from.getY();
            double dz = to.getZ() - from.getZ();
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            // Ignore teleports and vehicle jumps; ordinary movement counts.
            if (distance > 0.01 && distance <= 32) {
                double accumulated = travel.merge(player.getUniqueId(), distance, Double::sum);
                if (accumulated >= 1.0) {
                    travel.put(player.getUniqueId(), accumulated - Math.floor(accumulated));
                    objectives.handle(player, ObjectiveType.TRAVEL_DISTANCE, "*", Math.floor(accumulated));
                }
            }
        }
        checkLocation(player, to);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        if (skip(player)) {
            return;
        }
        lastPos.remove(player.getUniqueId());
        checkLocation(player, player.getLocation());
    }

    /** Also called on join so world/biome visits register without moving. */
    public void checkLocation(Player player) {
        checkLocation(player, player.getLocation());
    }

    private void checkLocation(Player player, Location location) {
        BlockPos pos = BlockPos.of(location);
        if (pos.equals(lastPos.get(player.getUniqueId()))) {
            return;
        }
        lastPos.put(player.getUniqueId(), pos);
        objectives.handle(player, ObjectiveType.DISCOVER_BIOME,
                location.getBlock().getBiome().getKey().getKey(), 1);
        objectives.handle(player, ObjectiveType.VISIT_WORLD, location.getWorld().getName(), 1);
        objectives.handleLocation(player);
    }

    public void unload(UUID playerUuid) {
        travel.remove(playerUuid);
        lastPos.remove(playerUuid);
    }
}
