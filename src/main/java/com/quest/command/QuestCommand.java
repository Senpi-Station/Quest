package com.quest.command;

import com.quest.QuestPlugin;
import com.quest.quest.QuestPeriod;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Locale;

/** Player command: opens the quest journal or one of its sections. */
public final class QuestCommand implements CommandExecutor {

    private final QuestPlugin plugin;

    public QuestCommand(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, String @NotNull [] args) {
        if (!(sender instanceof Player player)) {
            plugin.messages().send(sender, "players-only");
            return true;
        }
        if (!player.hasPermission("quest.use")) {
            plugin.messages().send(player, "no-permission");
            return true;
        }
        if (plugin.playerQuests().cache(player.getUniqueId()) == null) {
            plugin.messages().send(player, "quest.loading");
            return true;
        }
        if (args.length == 0) {
            if (!guiEnabled(player)) {
                return true;
            }
            plugin.guiManager().openMain(player);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "daily" -> openGui(player, () -> plugin.guiManager().openList(player, QuestPeriod.DAILY, null, 0));
            case "weekly" -> openGui(player, () -> plugin.guiManager().openList(player, QuestPeriod.WEEKLY, null, 0));
            case "chains" -> openGui(player, () -> plugin.guiManager().openChains(player));
            case "history" -> openGui(player, () -> plugin.guiManager().openHistory(player, 0));
            case "stats" -> openGui(player, () -> plugin.guiManager().openStats(player));
            case "admin" -> plugin.adminCommand().execute(sender,
                    Arrays.copyOfRange(args, 1, args.length));
            default -> plugin.messages().send(player, "command.unknown");
        }
        return true;
    }

    private boolean guiEnabled(Player player) {
        if (!plugin.configManager().gui().enabled()) {
            plugin.messages().send(player, "gui.disabled");
            return false;
        }
        return true;
    }

    private void openGui(Player player, Runnable opener) {
        if (guiEnabled(player)) {
            opener.run();
        }
    }
}
