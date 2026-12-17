package com.quest.listener;

import com.quest.QuestPlugin;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

public final class PlayerQuitListener implements Listener {

    private final QuestPlugin plugin;

    public PlayerQuitListener(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        plugin.explorationListener().unload(event.getPlayer().getUniqueId());
        plugin.playerQuests().onQuit(event.getPlayer());
    }
}
