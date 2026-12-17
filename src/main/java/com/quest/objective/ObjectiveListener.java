package com.quest.objective;

import com.quest.QuestPlugin;

import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;

/** Shared helpers for the objective listeners. */
public abstract class ObjectiveListener implements Listener {

    protected final QuestPlugin plugin;
    protected final ObjectiveService objectives;

    protected ObjectiveListener(QuestPlugin plugin) {
        this.plugin = plugin;
        this.objectives = plugin.objectiveService();
    }

    /** True when the event must not count (creative mode by default). */
    protected boolean skip(Player player) {
        if (player == null) {
            return true;
        }
        return plugin.configManager().antiFarming().ignoreCreative()
                && player.getGameMode() == GameMode.CREATIVE;
    }
}
