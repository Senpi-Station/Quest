package com.quest.config;

import com.quest.chains.QuestChain;
import com.quest.quest.QuestObjectiveTemplate;
import com.quest.quest.QuestPeriod;
import com.quest.util.ValidationUtil;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/** Loads quest chains from chains.yml. An empty chains section is valid (no chains). */
public final class ChainLoader {

    private final Logger logger;

    public ChainLoader(Logger logger) {
        this.logger = logger;
    }

    public Map<String, QuestChain> load(File file) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = yaml.getConfigurationSection("chains");
        if (section == null) {
            return Map.of();
        }
        Map<String, QuestChain> chains = new LinkedHashMap<>();
        for (String key : section.getKeys(false)) {
            chains.put(key, loadOne(key, section.getConfigurationSection(key)));
        }
        logger.info("Loaded " + chains.size() + " quest chains");
        return chains;
    }

    private QuestChain loadOne(String key, ConfigurationSection section) {
        String context = "chains.yml: chains." + key;
        if (section == null) {
            throw new ConfigException(context + " must be a section");
        }
        String id = ValidationUtil.id(key, context + " id");
        String name = section.getString("name", key);
        String description = section.getString("description", "");
        String icon = section.getString("icon", "PAPER");
        boolean continueAcrossCycles = section.getBoolean("continue-across-cycles", true);
        QuestPeriod resetPeriod = QuestPeriod.WEEKLY;
        String resetRaw = section.getString("reset-period");
        if (resetRaw != null) {
            try {
                resetPeriod = QuestPeriod.valueOf(resetRaw.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                throw new ConfigException(context + ".reset-period must be DAILY or WEEKLY");
            }
            if (!resetPeriod.isTimed()) {
                throw new ConfigException(context + ".reset-period must be DAILY or WEEKLY");
            }
        }

        List<Map<?, ?>> stageMaps = section.getMapList("stages");
        if (stageMaps.isEmpty()) {
            throw new ConfigException(context + ".stages must contain at least one stage");
        }
        List<QuestChain.Stage> stages = new ArrayList<>();
        int index = 1;
        for (Map<?, ?> stageMap : stageMaps) {
            String stageContext = context + ".stages[" + index + "]";
            Object nameRaw = stageMap.get("name");
            String stageName = nameRaw == null ? "Stage " + index : nameRaw.toString();
            Object rewardRaw = stageMap.get("reward");
            double reward;
            if (rewardRaw instanceof Number number) {
                reward = number.doubleValue();
            } else {
                throw new ConfigException(stageContext + ".reward must be a number");
            }
            if (reward < 0 || Double.isNaN(reward) || Double.isInfinite(reward)) {
                throw new ConfigException(stageContext + ".reward must be finite and >= 0");
            }
            Object objectivesRaw = stageMap.get("objectives");
            if (!(objectivesRaw instanceof List<?> list) || list.isEmpty()) {
                throw new ConfigException(stageContext + ".objectives must contain at least one objective");
            }
            List<QuestObjectiveTemplate> objectives = new ArrayList<>();
            int objectiveIndex = 1;
            for (Object objectiveRaw : list) {
                if (!(objectiveRaw instanceof Map<?, ?> objectiveMap)) {
                    throw new ConfigException(stageContext + ".objectives[" + objectiveIndex + "] must be a mapping");
                }
                objectives.add(ObjectiveTemplateParser.parse(objectiveMap,
                        stageContext + ".objectives[" + objectiveIndex + "]"));
                objectiveIndex++;
            }
            try {
                stages.add(new QuestChain.Stage(stageName, reward, objectives));
            } catch (IllegalArgumentException exception) {
                throw new ConfigException(stageContext + ": " + exception.getMessage(), exception);
            }
            index++;
        }
        try {
            return new QuestChain(id, name, description, icon, continueAcrossCycles, resetPeriod, stages);
        } catch (IllegalArgumentException exception) {
            throw new ConfigException(context + ": " + exception.getMessage(), exception);
        }
    }
}
