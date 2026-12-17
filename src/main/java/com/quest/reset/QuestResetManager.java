package com.quest.reset;

import com.quest.QuestPlugin;
import com.quest.player.PlayerQuestCache;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;

/**
 * Repeating safety-net tasks: cycle changes for online players, periodic saves,
 * automatic backups, placed-block memory cleanup and GUI refresh.
 */
public final class QuestResetManager {

    private final QuestPlugin plugin;
    private final List<BukkitTask> tasks = new ArrayList<>();
    private long lastBackupAt;

    public QuestResetManager(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::cycleTick, 20L * 5, 20L * 60));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> plugin.playerQuests().saveAll(),
                20L * 30, 20L * 30));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::backupTick, 20L * 60 * 5, 20L * 60 * 30));
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> plugin.placedBlockTracker().cleanup(),
                20L * 60, 20L * 60 * 5));
        int refresh = Math.max(1, plugin.configManager().gui().refreshSeconds());
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, this::guiTick, 20L * refresh, 20L * refresh));
    }

    private void cycleTick() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            PlayerQuestCache cache = plugin.playerQuests().cache(player.getUniqueId());
            if (cache != null && cache.loaded()) {
                plugin.playerQuests().ensureAssignments(player, cache);
            }
        }
    }

    private void backupTick() {
        if (!plugin.configManager().database().backupEnabled()) {
            return;
        }
        long interval = plugin.configManager().database().backupEveryHours() * 3_600_000L;
        long now = System.currentTimeMillis();
        if (lastBackupAt != 0 && now - lastBackupAt < interval) {
            return;
        }
        lastBackupAt = now;
        plugin.backupService().backupNow()
                .thenCompose(path -> plugin.backupService()
                        .prune(plugin.configManager().database().backupKeep()))
                .exceptionally(error -> {
                    plugin.getLogger().warning("Automatic database backup failed: "
                            + com.quest.storage.DatabaseManager.unwrap(error).getMessage());
                    return null;
                });
    }

    private void guiTick() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            plugin.guiManager().refresh(player);
        }
    }

    public void stop() {
        for (BukkitTask task : tasks) {
            task.cancel();
        }
        tasks.clear();
    }
}
