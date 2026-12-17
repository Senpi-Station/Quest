package com.quest.config;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The bundled YAML resources must parse and contain the sections the plugin expects. */
class ResourcesYamlTest {

    @SuppressWarnings("unchecked")
    private Map<String, Object> load(String resource) {
        try (InputStream in = getClass().getResourceAsStream("/" + resource)) {
            assertNotNull(in, resource + " is missing from the jar resources");
            return new Yaml().load(in);
        } catch (Exception exception) {
            throw new AssertionError("Could not parse " + resource, exception);
        }
    }

    @Test
    void pluginYmlTargetsPaper264() {
        Map<String, Object> yml = load("plugin.yml");
        assertEquals("Quest", yml.get("name"));
        assertEquals("com.quest.QuestPlugin", yml.get("main"));
        assertEquals("26.4", yml.get("api-version"));
        assertNotNull(((Map<?, ?>) yml.get("commands")).get("quests"));
        assertNotNull(((Map<?, ?>) yml.get("commands")).get("quest"));
        Map<String, Object> permissions = (Map<String, Object>) yml.get("permissions");
        for (String permission : List.of("quest.use", "quest.admin", "quest.admin.reload",
                "quest.admin.info", "quest.admin.debug", "quest.admin.reset", "quest.admin.regenerate",
                "quest.admin.resetall", "quest.admin.transactions", "quest.admin.reconcile",
                "quest.admin.backup")) {
            assertTrue(permissions.containsKey(permission), "missing permission " + permission);
        }
    }

    @Test
    void configHasSevenDailyAndFiveWeeklyDefaults() {
        Map<String, Object> config = load("config.yml");
        Map<String, Object> quests = (Map<String, Object>) config.get("quests");
        assertEquals(7, quests.get("daily-count"));
        assertEquals(5, quests.get("weekly-count"));
        assertNotNull(config.get("reset"));
        assertNotNull(config.get("database"));
        assertNotNull(config.get("anti-farming"));
    }

    @Test
    void questTemplatesAreWellFormed() {
        Map<String, Object> yml = load("quests.yml");
        Map<String, Object> templates = (Map<String, Object>) yml.get("templates");
        assertNotNull(templates);
        assertTrue(templates.size() >= 20, "expected a healthy built-in library, got " + templates.size());
        for (Map.Entry<String, Object> entry : templates.entrySet()) {
            Map<String, Object> template = (Map<String, Object>) entry.getValue();
            assertNotNull(template.get("category"), entry.getKey() + " has no category");
            assertNotNull(template.get("difficulty"), entry.getKey() + " has no difficulty");
            List<Object> objectives = (List<Object>) template.get("objectives");
            assertNotNull(objectives, entry.getKey() + " has no objectives");
            assertFalse(objectives.isEmpty(), entry.getKey() + " has an empty objectives list");
        }
    }

    @Test
    void guiDefinesEveryMenu() {
        Map<String, Object> gui = load("gui.yml");
        Map<String, Object> menus = (Map<String, Object>) gui.get("menus");
        for (String id : List.of("main", "daily", "weekly", "categories", "detail", "chains", "history", "stats")) {
            assertNotNull(menus.get(id), "gui.yml is missing menu " + id);
        }
        assertNotNull(gui.get("sounds"));
        assertNotNull(gui.get("quest-items"));
    }

    @Test
    void messagesContainCoreKeys() {
        Map<String, Object> messages = load("messages.yml");
        for (String key : List.of("prefix", "no-permission", "quest.completed", "quest.reward-paid",
                "quest.reward-failed", "chain.completed", "admin.reconcile-usage")) {
            assertTrue(messages.containsKey(key), "messages.yml is missing " + key);
        }
    }

    @Test
    void chainsHaveStages() {
        Map<String, Object> yml = load("chains.yml");
        Map<String, Object> chains = (Map<String, Object>) yml.get("chains");
        assertNotNull(chains);
        assertFalse(chains.isEmpty());
        for (Map.Entry<String, Object> entry : chains.entrySet()) {
            Map<String, Object> chain = (Map<String, Object>) entry.getValue();
            List<Object> stages = (List<Object>) chain.get("stages");
            assertNotNull(stages, entry.getKey() + " has no stages");
            assertFalse(stages.isEmpty());
        }
    }

    @Test
    void bundledMaterialTargetsAndAmountsAreValid() {
        validateObjectives("quests.yml", "templates");
        validateObjectives("chains.yml", "chains");
    }

    @Test
    void guiMaterialsExist() {
        walkForMaterials(load("gui.yml"), "gui.yml");
    }

    private void walkForMaterials(Object node, String path) {
        if (node instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if ("material".equals(String.valueOf(entry.getKey())) && entry.getValue() instanceof String value) {
                    org.junit.jupiter.api.Assertions.assertNotNull(
                            org.bukkit.Material.matchMaterial(value.toUpperCase(java.util.Locale.ROOT)),
                            path + ": unknown material " + value);
                } else {
                    walkForMaterials(entry.getValue(), path + "." + entry.getKey());
                }
            }
        } else if (node instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                walkForMaterials(list.get(i), path + "[" + i + "]");
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void validateObjectives(String resource, String rootKey) {
        Map<String, Object> roots = (Map<String, Object>) load(resource).get(rootKey);
        assertNotNull(roots, resource + " has no " + rootKey);
        for (Map.Entry<String, Object> entry : roots.entrySet()) {
            Map<String, Object> definition = (Map<String, Object>) entry.getValue();
            List<List<Object>> objectiveLists = new java.util.ArrayList<>();
            if (definition.get("objectives") instanceof List<?> objectives) {
                objectiveLists.add((List<Object>) objectives);
            }
            if (definition.get("stages") instanceof List<?> stages) {
                for (Object stage : stages) {
                    Object stageObjectives = ((Map<String, Object>) stage).get("objectives");
                    if (stageObjectives instanceof List<?> list) {
                        objectiveLists.add((List<Object>) list);
                    }
                }
            }
            for (List<Object> objectives : objectiveLists) {
                for (Object objectiveObject : objectives) {
                    Map<String, Object> objective = (Map<String, Object>) objectiveObject;
                    String type = String.valueOf(objective.get("type")).toUpperCase(java.util.Locale.ROOT);
                    Object targetsObject = objective.get("targets");
                    List<String> targets = new java.util.ArrayList<>();
                    if (targetsObject instanceof List<?> list) {
                        for (Object target : list) {
                            targets.add(String.valueOf(target).toUpperCase(java.util.Locale.ROOT));
                        }
                    } else if (targetsObject != null) {
                        targets.add(String.valueOf(targetsObject).toUpperCase(java.util.Locale.ROOT));
                    }
                    if (type.equals("MINE_BLOCK") || type.equals("HARVEST_CROP")
                            || type.equals("CRAFT_ITEM") || type.equals("COLLECT_ITEM")
                            || type.equals("COLLECT_FARM_PRODUCT") || type.equals("PLACE_BLOCK")
                            || type.equals("CATCH_FISH")) {
                        for (String target : targets) {
                            org.junit.jupiter.api.Assertions.assertTrue(
                                    com.quest.objective.TargetGroups.isMaterialGroup(target)
                                            || org.bukkit.Material.matchMaterial(target) != null,
                                    resource + " " + entry.getKey() + ": unknown material target " + target);
                        }
                    }
                    Object amount = objective.get("amount");
                    if (amount instanceof Number number) {
                        org.junit.jupiter.api.Assertions.assertTrue(number.intValue() >= 1,
                                resource + " " + entry.getKey() + ": amount must be >= 1");
                    } else if (amount instanceof Map<?, ?> range) {
                        int min = ((Number) range.get("min")).intValue();
                        int max = ((Number) range.get("max")).intValue();
                        org.junit.jupiter.api.Assertions.assertTrue(min >= 1 && max >= min,
                                resource + " " + entry.getKey() + ": invalid amount range " + range);
                    } else {
                        org.junit.jupiter.api.Assertions.fail(
                                resource + " " + entry.getKey() + ": amount missing or malformed");
                    }
                }
            }
        }
    }
}
