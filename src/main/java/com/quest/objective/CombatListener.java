package com.quest.objective;

import com.quest.QuestPlugin;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;

import java.util.LinkedHashSet;
import java.util.Set;

/** Combat objectives: player kills, group aliases, spawner-mob protection. */
public final class CombatListener extends ObjectiveListener {

    public CombatListener(QuestPlugin plugin) {
        super(plugin);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        Player killer = entity.getKiller();
        if (killer == null || skip(killer)) {
            return;
        }
        if (plugin.configManager().antiFarming().ignoreSpawnerMobs()) {
            CreatureSpawnEvent.SpawnReason reason = entity.getEntitySpawnReason();
            if (reason == CreatureSpawnEvent.SpawnReason.SPAWNER
                    || reason == CreatureSpawnEvent.SpawnReason.SPAWNER_EGG) {
                return;
            }
        }
        Set<String> keys = new LinkedHashSet<>();
        keys.add(entity.getType().name());
        keys.addAll(TargetGroups.entityKeys(entity));
        objectives.handle(killer, ObjectiveType.KILL_ENTITY, keys, 1);
    }
}
