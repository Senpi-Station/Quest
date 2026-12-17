package com.quest.config;

import com.quest.objective.ObjectiveType;
import com.quest.quest.QuestCategory;
import com.quest.quest.QuestDifficulty;
import com.quest.quest.QuestObjectiveTemplate;
import com.quest.quest.QuestPeriod;
import com.quest.quest.QuestTemplate;
import com.quest.util.ValidationUtil;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/** Loads quest templates from quests.yml. */
public final class QuestTemplateLoader {

    private final Logger logger;

    public QuestTemplateLoader(Logger logger) {
        this.logger = logger;
    }

    public Map<String, QuestTemplate> load(File file) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("templates");
        if (section == null) {
            throw new ConfigException("quests.yml: missing 'templates' section");
        }
        Map<String, QuestTemplate> templates = new LinkedHashMap<>();
        for (String key : section.getKeys(false)) {
            templates.put(key, loadOne(key, section.getConfigurationSection(key)));
        }
        if (templates.isEmpty()) {
            throw new ConfigException("quests.yml: no quest templates defined");
        }
        logger.info("Loaded " + templates.size() + " quest templates");
        return templates;
    }

    private QuestTemplate loadOne(String key, ConfigurationSection section) {
        String context = "quests.yml: templates." + key;
        if (section == null) {
            throw new ConfigException(context + " must be a section");
        }
        String id = ValidationUtil.id(key, context + " id");
        String name = section.getString("name", key);
        QuestCategory category = enumValue(QuestCategory.class, section.getString("category"), context + ".category");
        QuestDifficulty difficulty = enumValue(QuestDifficulty.class, section.getString("difficulty"),
                context + ".difficulty");
        int weight = section.getInt("weight", 10);
        if (weight < 1) {
            throw new ConfigException(context + ".weight must be >= 1");
        }

        Set<QuestPeriod> periods = EnumSet.noneOf(QuestPeriod.class);
        for (String raw : section.getStringList("periods")) {
            QuestPeriod period = enumValue(QuestPeriod.class, raw, context + ".periods");
            if (!period.isTimed()) {
                throw new ConfigException(context + ".periods may only contain DAILY or WEEKLY");
            }
            periods.add(period);
        }
        if (periods.isEmpty()) {
            periods.add(QuestPeriod.DAILY);
            periods.add(QuestPeriod.WEEKLY);
        }

        double minReward;
        double maxReward;
        Object reward = section.get("reward");
        if (reward instanceof Number number) {
            minReward = maxReward = number.doubleValue();
        } else if (reward instanceof ConfigurationSection rewardSection) {
            minReward = rewardSection.getDouble("min", 100);
            maxReward = rewardSection.getDouble("max", minReward);
        } else if (reward == null) {
            minReward = 100;
            maxReward = 200;
        } else {
            throw new ConfigException(context + ".reward must be a number or {min, max}");
        }
        ValidationUtil.range(minReward, maxReward, context + ".reward");

        List<Map<?, ?>> objectiveMaps = section.getMapList("objectives");
        if (objectiveMaps.isEmpty()) {
            throw new ConfigException(context + ".objectives must contain at least one objective");
        }
        List<QuestObjectiveTemplate> objectives = objectiveMaps.stream()
                .map(map -> ObjectiveTemplateParser.parse(map, context + ".objectives"))
                .toList();
        for (QuestObjectiveTemplate objective : objectives) {
            if (!objective.type().category().equals(category)) {
                logger.warning(context + ": objective " + objective.type()
                        + " belongs to category " + objective.type().category() + " but the quest is " + category);
            }
        }

        try {
            return new QuestTemplate(id, name, category, difficulty, weight, periods, minReward, maxReward, objectives);
        } catch (IllegalArgumentException exception) {
            throw new ConfigException(context + ": " + exception.getMessage(), exception);
        }
    }

    private <E extends Enum<E>> E enumValue(Class<E> type, String raw, String context) {
        if (raw == null) {
            throw new ConfigException(context + " is missing");
        }
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ConfigException(context + ": unknown value '" + raw + "'");
        }
    }
}
