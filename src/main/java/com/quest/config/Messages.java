package com.quest.config;

import com.quest.QuestPlugin;
import com.quest.util.MessageUtil;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.Map;

/** All player facing text comes from messages.yml. */
public final class Messages {

    private final QuestPlugin plugin;
    private FileConfiguration config;
    private String prefix;

    public Messages(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        try (var bundled = plugin.getResource("messages.yml")) {
            config = YamlDefaults.loadWithDefaults(bundled, file);
        } catch (java.io.IOException exception) {
            throw new ConfigException("Could not read the bundled messages.yml", exception);
        }
        prefix = config.getString("prefix", "");
    }

    public Component get(String key, Map<String, String> placeholders) {
        String raw = config.getString(key);
        if (raw == null) {
            return Component.text("<missing message: " + key + ">").color(NamedTextColor.RED);
        }
        Map<String, String> merged = MessageUtil.merge(placeholders == null ? Map.of() : placeholders,
                "prefix", prefix == null ? "" : prefix);
        return MessageUtil.parse(MessageUtil.replace(raw, merged));
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        sender.sendMessage(get(key, placeholders));
    }

    public void send(CommandSender sender, String key, String... pairs) {
        send(sender, key, MessageUtil.placeholders(pairs));
    }
}
