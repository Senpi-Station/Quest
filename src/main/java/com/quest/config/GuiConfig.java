package com.quest.config;

import com.quest.QuestPlugin;
import com.quest.quest.QuestCategory;

import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * gui.yml: menu titles, sizes, decorative borders, every button's slot/material/
 * name/lore, page layouts, category icons and sounds. Validate-then-swap on reload.
 */
public final class GuiConfig {

    public record Button(int slot, Material material, String name, List<String> lore) {
        public Button {
            lore = lore == null ? List.of() : List.copyOf(lore);
            name = name == null ? "" : name;
        }
    }

    public record Menu(String title, int size, boolean border, Material borderMaterial,
                       Map<String, Button> buttons, List<Integer> itemSlots,
                       Map<QuestCategory, Integer> categorySlots,
                       int detailSlot, int statsSlot) {

        public Button button(String key) {
            return buttons.get(key);
        }
    }

    /** Configurable name/lore template for generated items (quests, chains, history, stats). */
    public record ItemText(String name, List<String> lore) {
        public ItemText {
            name = name == null ? "" : name;
            lore = lore == null ? List.of() : List.copyOf(lore);
        }
    }

    private static final List<String> REQUIRED_MENUS = List.of(
            "main", "daily", "weekly", "categories", "detail", "chains", "chain-detail", "history", "stats");

    private final QuestPlugin plugin;
    private Map<String, Menu> menus = Map.of();
    private Map<String, Sound> sounds = Map.of();
    private Map<QuestCategory, Button> categoryItems = Map.of();
    private Map<QuestCategory, Material> questItemMaterials = Map.of();
    private Material questItemDefault = Material.PAPER;
    private Material completedMaterial = Material.LIME_DYE;
    private boolean glowWhenCompleted = true;
    private ItemText questItemText = new ItemText("{quest}", List.of());
    private ItemText chainItemText = new ItemText("{chain}", List.of());
    private ItemText chainStageItemText = new ItemText("{stage}", List.of());
    private ItemText historyItemText = new ItemText("{quest}", List.of());
    private ItemText statisticsItemText = new ItemText("{player}", List.of());
    private String objectiveLine = "&8» &7{objective} &8({progress}/{required})";
    private String objectiveLineCompleted = "&8» &a{objective} &8({progress}/{required})";

    public GuiConfig(QuestPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        File file = new File(plugin.getDataFolder(), "gui.yml");
        if (!file.exists()) {
            plugin.saveResource("gui.yml", false);
        }
        YamlConfiguration yaml;
        try (var bundled = plugin.getResource("gui.yml")) {
            yaml = YamlDefaults.loadWithDefaults(bundled, file);
        } catch (java.io.IOException exception) {
            throw new ConfigException("Could not read the bundled gui.yml", exception);
        }
        ConfigurationSection menusSection = yaml.getConfigurationSection("menus");
        if (menusSection == null) {
            throw new ConfigException("gui.yml: missing 'menus' section");
        }
        Map<String, Menu> loadedMenus = new LinkedHashMap<>();
        for (String id : REQUIRED_MENUS) {
            loadedMenus.put(id, parseMenu(id, menusSection.getConfigurationSection(id)));
        }

        Map<String, Sound> loadedSounds = new LinkedHashMap<>();
        ConfigurationSection soundsSection = yaml.getConfigurationSection("sounds");
        if (soundsSection != null) {
            for (String key : soundsSection.getKeys(false)) {
                loadedSounds.put(key, resolveSound(soundsSection.getString(key), "sounds." + key));
            }
        }

        Map<QuestCategory, Button> loadedCategories = new EnumMap<>(QuestCategory.class);
        ConfigurationSection categorySection = yaml.getConfigurationSection("category-items");
        for (QuestCategory category : QuestCategory.values()) {
            ConfigurationSection item = categorySection == null ? null
                    : categorySection.getConfigurationSection(category.name());
            if (item == null) {
                loadedCategories.put(category, new Button(-1, Material.PAPER,
                        category.displayName(), List.of(category.description())));
            } else {
                loadedCategories.put(category, parseButton(item, "category-items." + category.name(), false));
            }
        }

        Map<QuestCategory, Material> loadedQuestMaterials = new EnumMap<>(QuestCategory.class);
        ConfigurationSection questItems = yaml.getConfigurationSection("quest-items");
        if (questItems != null) {
            ConfigurationSection byCategory = questItems.getConfigurationSection("material-by-category");
            if (byCategory != null) {
                for (String key : byCategory.getKeys(false)) {
                    QuestCategory category;
                    try {
                        category = QuestCategory.valueOf(key.toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException exception) {
                        throw new ConfigException("gui.yml: quest-items.material-by-category has unknown category '" + key + "'");
                    }
                    loadedQuestMaterials.put(category, material(byCategory.getString(key),
                            "quest-items.material-by-category." + key));
                }
            }
            questItemDefault = material(questItems.getString("material-default", "PAPER"),
                    "quest-items.material-default");
            completedMaterial = material(questItems.getString("material-completed", "LIME_DYE"),
                    "quest-items.material-completed");
            glowWhenCompleted = questItems.getBoolean("glow-when-completed", true);
            questItemText = itemText(questItems,
                    new ItemText("{quest}", List.of()));
            objectiveLine = questItems.getString("objective-line",
                    "&8» &7{objective} &8({progress}/{required})");
            objectiveLineCompleted = questItems.getString("objective-line-completed",
                    "&8» &a{objective} &8({progress}/{required})");
        }
        chainItemText = itemText(yaml.getConfigurationSection("chain-items"),
                new ItemText("{chain}", List.of()));
        chainStageItemText = itemText(yaml.getConfigurationSection("chain-stage-items"),
                new ItemText("{stage}", List.of()));
        historyItemText = itemText(yaml.getConfigurationSection("history-items"),
                new ItemText("{quest}", List.of()));
        statisticsItemText = itemText(yaml.getConfigurationSection("statistics-items"),
                new ItemText("{player}", List.of()));

        this.menus = Map.copyOf(loadedMenus);
        this.sounds = Map.copyOf(loadedSounds);
        this.categoryItems = Map.copyOf(loadedCategories);
        this.questItemMaterials = Map.copyOf(loadedQuestMaterials);
    }

    private Menu parseMenu(String id, ConfigurationSection section) {
        if (section == null) {
            throw new ConfigException("gui.yml: menus." + id + " is missing");
        }
        String context = "gui.yml: menus." + id;
        String title = section.getString("title");
        if (title == null) {
            throw new ConfigException(context + ".title is missing");
        }
        int size = section.getInt("size", 54);
        if (size < 9 || size > 54 || size % 9 != 0) {
            throw new ConfigException(context + ".size must be a multiple of 9 between 9 and 54 (got " + size + ")");
        }
        boolean border = section.getBoolean("border.enabled", true);
        Material borderMaterial = material(section.getString("border.material", "BLACK_STAINED_GLASS_PANE"),
                context + ".border.material");

        Set<Integer> usedSlots = new HashSet<>();
        Map<String, Button> buttons = new LinkedHashMap<>();
        ConfigurationSection buttonsSection = section.getConfigurationSection("buttons");
        if (buttonsSection != null) {
            for (String key : buttonsSection.getKeys(false)) {
                Button button = parseButton(buttonsSection.getConfigurationSection(key),
                        context + ".buttons." + key, true);
                checkSlot(button.slot(), size, usedSlots, context + ".buttons." + key);
                buttons.put(key, button);
            }
        }

        List<Integer> itemSlots = new ArrayList<>();
        for (int slot : section.getIntegerList("item-slots")) {
            checkSlot(slot, size, usedSlots, context + ".item-slots");
            itemSlots.add(slot);
        }

        Map<QuestCategory, Integer> categorySlots = new EnumMap<>(QuestCategory.class);
        ConfigurationSection categoriesSection = section.getConfigurationSection("category-slots");
        if (categoriesSection != null) {
            for (String key : categoriesSection.getKeys(false)) {
                QuestCategory category;
                try {
                    category = QuestCategory.valueOf(key.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException exception) {
                    throw new ConfigException(context + ".category-slots has unknown category '" + key + "'");
                }
                int slot = categoriesSection.getInt(key);
                checkSlot(slot, size, usedSlots, context + ".category-slots." + key);
                categorySlots.put(category, slot);
            }
        }

        int detailSlot = optionalSlot(section.getInt("detail-slot", -1), size, usedSlots, context + ".detail-slot");
        int statsSlot = optionalSlot(section.getInt("stats-slot", -1), size, usedSlots, context + ".stats-slot");

        return new Menu(title, size, border, borderMaterial, Map.copyOf(buttons), List.copyOf(itemSlots),
                Map.copyOf(categorySlots), detailSlot, statsSlot);
    }

    private Button parseButton(ConfigurationSection section, String context, boolean requireSlot) {
        if (section == null) {
            throw new ConfigException(context + " is missing");
        }
        int slot = requireSlot ? section.getInt("slot", -1) : -1;
        if (requireSlot && slot < 0) {
            throw new ConfigException(context + ".slot is missing");
        }
        Material material = material(section.getString("material"), context + ".material");
        return new Button(slot, material, section.getString("name", ""), section.getStringList("lore"));
    }

    private void checkSlot(int slot, int size, Set<Integer> used, String context) {
        if (slot < 0 || slot >= size) {
            throw new ConfigException(context + ": slot " + slot + " is outside the inventory (0.." + (size - 1) + ")");
        }
        if (!used.add(slot)) {
            throw new ConfigException(context + ": slot " + slot + " is used twice");
        }
    }

    private int optionalSlot(int slot, int size, Set<Integer> used, String context) {
        if (slot < 0) {
            return -1;
        }
        checkSlot(slot, size, used, context);
        return slot;
    }

    private Material material(String raw, String context) {
        if (raw == null) {
            throw new ConfigException("gui.yml: " + context + " is missing");
        }
        Material material = Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT));
        if (material == null) {
            throw new ConfigException("gui.yml: " + context + ": unknown material '" + raw + "'");
        }
        return material;
    }

    private Sound resolveSound(String raw, String context) {        if (raw == null) {
            throw new ConfigException("gui.yml: " + context + " is missing");
        }
        String wanted = raw.trim();
        String wantedNormalized = normalizeSound(wanted);
        for (Sound sound : Registry.SOUNDS) {
            String key = sound.key().value();
            if (key.equalsIgnoreCase(wanted)
                    || normalizeSound(key).equals(wantedNormalized)
                    || (sound.name() != null && sound.name().equalsIgnoreCase(wanted))) {
                return sound;
            }
        }
        throw new ConfigException("gui.yml: " + context + ": unknown sound '" + raw + "'");
    }

    /** "block.ender_chest.open" and "BLOCK_ENDER_CHEST_OPEN" normalize to the same token. */
    private static String normalizeSound(String value) {
        return value.toUpperCase(Locale.ROOT).replace('.', '_').replace(':', '_');
    }

    private ItemText itemText(ConfigurationSection section, ItemText fallback) {
        if (section == null) {
            return fallback;
        }
        return new ItemText(section.getString("name", fallback.name()), section.getStringList("lore"));
    }

    public Menu menu(String id) {
        Menu menu = menus.get(id);
        if (menu == null) {
            throw new IllegalStateException("gui.yml has no menu '" + id + "'");
        }
        return menu;
    }

    public Sound sound(String key) {
        return sounds.get(key);
    }

    public Button categoryItem(QuestCategory category) {
        return categoryItems.getOrDefault(category,
                new Button(-1, Material.PAPER, category.displayName(), List.of(category.description())));
    }

    public Material questItemMaterial(QuestCategory category) {
        return questItemMaterials.getOrDefault(category, questItemDefault);
    }

    public Material completedMaterial() {
        return completedMaterial;
    }

    public boolean glowWhenCompleted() {
        return glowWhenCompleted;
    }

    public ItemText questItemText() {
        return questItemText;
    }

    public ItemText chainItemText() {
        return chainItemText;
    }

    public ItemText chainStageItemText() {
        return chainStageItemText;
    }

    public ItemText historyItemText() {
        return historyItemText;
    }

    public ItemText statisticsItemText() {
        return statisticsItemText;
    }

    public String objectiveLine() {
        return objectiveLine;
    }

    public String objectiveLineCompleted() {
        return objectiveLineCompleted;
    }
}
