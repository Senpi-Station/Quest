package com.quest.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Merges keys from the bundled default YAML into the user's file in memory.
 * Upgrading the plugin therefore never breaks on a newly added menu or message,
 * while the user's file is left untouched (no surprise rewrites).
 */
public final class YamlDefaults {

    private YamlDefaults() {
    }

    public static YamlConfiguration loadWithDefaults(InputStream bundledDefaults, File userFile) {
        YamlConfiguration user = YamlConfiguration.loadConfiguration(userFile);
        if (bundledDefaults != null) {
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(bundledDefaults, StandardCharsets.UTF_8));
            mergeMissing(user, defaults);
        }
        return user;
    }

    public static void mergeMissing(ConfigurationSection target, ConfigurationSection defaults) {
        for (String key : defaults.getKeys(false)) {
            Object defaultValue = defaults.get(key);
            if (defaultValue instanceof ConfigurationSection defaultSection) {
                ConfigurationSection targetSection = target.getConfigurationSection(key);
                if (targetSection == null) {
                    targetSection = target.createSection(key);
                }
                mergeMissing(targetSection, defaultSection);
            } else if (!target.contains(key)) {
                target.set(key, defaultValue);
            }
        }
    }
}
