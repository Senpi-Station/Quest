package com.quest.command;

import com.quest.QuestPlugin;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Tab completion for /quests, /quest and /quest admin subcommands. */
public final class QuestTabCompleter implements TabCompleter {

    private static final List<String> PLAYER_SUBCOMMANDS =
            List.of("daily", "weekly", "chains", "history", "stats", "admin");

    private final QuestPlugin plugin;

    public QuestTabCompleter(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                     @NotNull String alias, String @NotNull [] args) {
        if (command.getName().equalsIgnoreCase("quests")) {
            if (args.length == 1) {
                return filter(PLAYER_SUBCOMMANDS, args[0]);
            }
            if (args[0].equalsIgnoreCase("admin")) {
                return completeAdmin(sender, args, 0);
            }
            return List.of();
        }
        // /quest admin ...
        if (args.length == 1) {
            return filter(List.of("admin"), args[0]);
        }
        if (args[0].equalsIgnoreCase("admin")) {
            return completeAdmin(sender, args, 0);
        }
        return List.of();
    }

    /** {@code adminIndex} is the position of the "admin" argument. */
    private List<String> completeAdmin(CommandSender sender, String[] args, int adminIndex) {
        int position = args.length - adminIndex - 1;
        if (position == 1) {
            return filter(QuestAdminCommand.subcommands(), args[args.length - 1]);
        }
        if (position == 2) {
            String sub = args[adminIndex + 1].toLowerCase(Locale.ROOT);
            if (sub.equals("reconcile")) {
                return filter(new ArrayList<>(plugin.rewardService().recentTransactionIds()), args[args.length - 1]);
            }
            if (List.of("reset", "regenerate", "transactions", "info").contains(sub)) {
                return filter(onlineNames(), args[args.length - 1]);
            }
            return List.of();
        }
        if (position == 3 && args[adminIndex + 1].equalsIgnoreCase("reconcile")) {
            return filter(List.of("mark-paid", "retry", "mark-failed"), args[args.length - 1]);
        }
        return List.of();
    }

    private List<String> onlineNames() {
        List<String> names = new ArrayList<>();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            names.add(player.getName());
        }
        return names;
    }

    private List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }
}
