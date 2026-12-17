package com.quest.config;

import com.quest.QuestPlugin;
import com.quest.generation.GenerationSettings;
import com.quest.quest.QuestCategory;
import com.quest.quest.QuestDifficulty;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Loads and validates config.yml. Any invalid value raises {@link ConfigException}
 * with the exact path, and the plugin refuses to run with a half-valid config.
 */
public final class ConfigManager {

    public record ResetSettings(ZoneId zone, LocalTime dailyTime, DayOfWeek weeklyDay, LocalTime weeklyTime) {
    }

    public record DatabaseSettings(String file, boolean backupEnabled, int backupEveryHours, int backupKeep) {
    }

    public record EconomySettings(boolean enabled, String currencyName) {
    }

    public record AntiFarmingSettings(boolean ignoreCreative, boolean ignorePlacedBlocks,
                                      int placedBlockMemoryMinutes, boolean ignoreSpawnerMobs,
                                      boolean requireFullyGrownCrops) {
    }

    public record GuiSettings(boolean enabled, int refreshSeconds) {
    }

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("H:mm");

    private final QuestPlugin plugin;
    private GenerationSettings generation;
    private ResetSettings reset;
    private DatabaseSettings database;
    private EconomySettings economy;
    private AntiFarmingSettings antiFarming;
    private GuiSettings gui;
    private boolean chainsEnabled;
    private boolean actionbarNotifications;
    private boolean titleNotifications;
    private boolean debug;
    private int recentTemplateAvoidanceDays;

    public ConfigManager(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    /** Loads the config file and validates every value before it is used. */
    public void load() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();

        int daily = config.getInt("quests.daily-count", 7);
        int weekly = config.getInt("quests.weekly-count", 5);
        if (daily < 0 || daily > 21) {
            throw new ConfigException("config.yml: quests.daily-count must be between 0 and 21 (got " + daily + ")");
        }
        if (weekly < 0 || weekly > 21) {
            throw new ConfigException("config.yml: quests.weekly-count must be between 0 and 21 (got " + weekly + ")");
        }
        int maxPerCategory = config.getInt("quests.max-per-category", 3);
        if (maxPerCategory < 0) {
            throw new ConfigException("config.yml: quests.max-per-category must be >= 0");
        }
        double rewardMultiplier = config.getDouble("quests.reward-multiplier", 1.0);
        if (!(rewardMultiplier >= 0) || Double.isNaN(rewardMultiplier) || Double.isInfinite(rewardMultiplier)) {
            throw new ConfigException("config.yml: quests.reward-multiplier must be a finite number >= 0");
        }
        recentTemplateAvoidanceDays = config.getInt("quests.recent-template-avoidance-days", 14);
        if (recentTemplateAvoidanceDays < 0) {
            throw new ConfigException("config.yml: quests.recent-template-avoidance-days must be >= 0");
        }

        Map<QuestDifficulty, Integer> difficultyWeights = weights(config, "quests.difficulty-weights",
                QuestDifficulty.class, GenerationSettings.defaults().difficultyWeights());
        Map<QuestCategory, Integer> categoryWeights = weights(config, "quests.category-weights",
                QuestCategory.class, GenerationSettings.defaults().categoryWeights());

        generation = new GenerationSettings(daily, weekly, difficultyWeights, categoryWeights,
                maxPerCategory, rewardMultiplier);

        reset = loadReset(config);
        database = loadDatabase(config);
        economy = new EconomySettings(config.getBoolean("economy.enabled", true),
                config.getString("economy.currency-name", "USD"));
        antiFarming = new AntiFarmingSettings(
                config.getBoolean("anti-farming.ignore-creative-mode", true),
                config.getBoolean("anti-farming.ignore-player-placed-blocks", true),
                Math.max(1, config.getInt("anti-farming.placed-block-memory-minutes", 10)),
                config.getBoolean("anti-farming.ignore-spawner-mobs", true),
                config.getBoolean("anti-farming.require-fully-grown-crops", true));
        chainsEnabled = config.getBoolean("chains.enabled", true);
        actionbarNotifications = config.getBoolean("notifications.actionbar", true);
        titleNotifications = config.getBoolean("notifications.titles", true);
        gui = new GuiSettings(config.getBoolean("gui.enabled", true),
                Math.max(1, config.getInt("gui.refresh-seconds", 5)));
        debug = config.getBoolean("logging.debug", false);

        plugin.getLogger().info("Reset timezone resolved to " + reset.zone()
                + " (daily " + reset.dailyTime() + ", weekly " + reset.weeklyDay() + " " + reset.weeklyTime() + ")");
    }

    private ResetSettings loadReset(FileConfiguration config) {
        String zoneName = config.getString("reset.timezone", "auto");
        ZoneId zone;
        if (zoneName == null || zoneName.isBlank() || zoneName.equalsIgnoreCase("auto")) {
            zone = ZoneId.systemDefault();
            plugin.getLogger().warning("config.yml: reset.timezone is 'auto'; using the server JVM timezone "
                    + zone + ". Set an explicit IANA zone to be safe.");
        } else {
            try {
                zone = ZoneId.of(zoneName);
            } catch (Exception exception) {
                throw new ConfigException("config.yml: reset.timezone '" + zoneName + "' is not a valid IANA zone", exception);
            }
        }
        LocalTime daily = time(config.getString("reset.daily-time", "00:00"), "reset.daily-time");
        DayOfWeek weeklyDay;
        try {
            weeklyDay = DayOfWeek.valueOf(config.getString("reset.weekly-day", "MONDAY")
                    .trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ConfigException("config.yml: reset.weekly-day must be a day name such as MONDAY");
        }
        LocalTime weekly = time(config.getString("reset.weekly-time", "00:00"), "reset.weekly-time");
        return new ResetSettings(zone, daily, weeklyDay, weekly);
    }

    private DatabaseSettings loadDatabase(FileConfiguration config) {
        String file = config.getString("database.file", "quests.db");
        if (file == null || file.isBlank()) {
            throw new ConfigException("config.yml: database.file must not be empty");
        }
        int hours = config.getInt("database.backup.every-hours", 24);
        if (hours < 1) {
            throw new ConfigException("config.yml: database.backup.every-hours must be >= 1");
        }
        int keep = config.getInt("database.backup.keep", 7);
        if (keep < 1) {
            throw new ConfigException("config.yml: database.backup.keep must be >= 1");
        }
        return new DatabaseSettings(file,
                config.getBoolean("database.backup.enabled", true), hours, keep);
    }

    private LocalTime time(String raw, String path) {
        if (raw == null) {
            throw new ConfigException("config.yml: " + path + " is missing");
        }
        try {
            return LocalTime.parse(raw.trim(), TIME_FORMAT);
        } catch (DateTimeParseException exception) {
            throw new ConfigException("config.yml: " + path + " must look like HH:mm (got '" + raw + "')", exception);
        }
    }

    private <E extends Enum<E>> Map<E, Integer> weights(FileConfiguration config, String path,
                                                        Class<E> type, Map<E, Integer> defaults) {
        Map<E, Integer> weights = new EnumMap<>(type);
        ConfigurationSection section = config.getConfigurationSection(path);
        if (section == null) {
            weights.putAll(defaults);
            return weights;
        }
        for (String key : section.getKeys(false)) {
            E value;
            try {
                value = Enum.valueOf(type, key.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                throw new ConfigException("config.yml: " + path + " has unknown key '" + key + "'");
            }
            int weight = section.getInt(key);
            if (weight < 0) {
                throw new ConfigException("config.yml: " + path + "." + key + " must be >= 0");
            }
            weights.put(value, weight);
        }
        for (Map.Entry<E, Integer> entry : defaults.entrySet()) {
            weights.putIfAbsent(entry.getKey(), entry.getValue());
        }
        return weights;
    }

    public GenerationSettings generation() {
        ensureLoaded();
        return generation;
    }

    public ResetSettings reset() {
        ensureLoaded();
        return reset;
    }

    public DatabaseSettings database() {
        ensureLoaded();
        return database;
    }

    public EconomySettings economy() {
        ensureLoaded();
        return economy;
    }

    public AntiFarmingSettings antiFarming() {
        ensureLoaded();
        return antiFarming;
    }

    public GuiSettings gui() {
        ensureLoaded();
        return gui;
    }

    public boolean chainsEnabled() {
        ensureLoaded();
        return chainsEnabled;
    }

    public boolean actionbarNotifications() {
        ensureLoaded();
        return actionbarNotifications;
    }

    public boolean titleNotifications() {
        ensureLoaded();
        return titleNotifications;
    }

    public boolean debug() {
        ensureLoaded();
        return debug;
    }

    public int recentTemplateAvoidanceDays() {
        ensureLoaded();
        return recentTemplateAvoidanceDays;
    }

    private void ensureLoaded() {
        if (generation == null) {
            throw new IllegalStateException("config.yml has not been loaded yet");
        }
    }
}
