package com.quest.gui;

import com.quest.QuestPlugin;
import com.quest.chains.QuestChain;
import com.quest.chains.QuestChainProgress;
import com.quest.config.GuiConfig;
import com.quest.quest.QuestCategory;
import com.quest.quest.QuestInstance;
import com.quest.quest.QuestObjective;
import com.quest.quest.QuestStatus;
import com.quest.storage.QuestRepository;
import com.quest.util.MessageUtil;
import com.quest.util.TimeUtil;

import net.kyori.adventure.text.Component;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Builds every GUI item. Items carry a persistent-data marker and, for buttons,
 * an action key - never display-name matching.
 */
public final class GuiItemFactory {

    private final QuestPlugin plugin;
    private final NamespacedKey actionKey;
    private final NamespacedKey markerKey;

    public GuiItemFactory(QuestPlugin plugin) {
        this.plugin = plugin;
        this.actionKey = new NamespacedKey(plugin, "gui-action");
        this.markerKey = new NamespacedKey(plugin, "gui-item");
    }

    public String action(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        return meta.getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
    }

    public ItemStack filler(Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.empty());
        meta.lore(List.of());
        meta.getPersistentDataContainer().set(markerKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack button(GuiConfig.Button button, Map<String, String> placeholders) {
        return button(button, placeholders, false);
    }

    public ItemStack button(GuiConfig.Button button, Map<String, String> placeholders, boolean glow) {
        return build(button.material(), button.name(), button.lore(), placeholders, null, glow, List.of());
    }

    public ItemStack actionButton(GuiConfig.Button button, Map<String, String> placeholders,
                                  String action, boolean glow) {
        return build(button.material(), button.name(), button.lore(), placeholders, action, glow, List.of());
    }

    public ItemStack categoryItem(QuestCategory category, int activeCount) {
        GuiConfig.Button button = plugin.guiConfig().categoryItem(category);
        Map<String, String> placeholders = MessageUtil.placeholders(
                "category", category.displayName(),
                "description", category.description(),
                "count", String.valueOf(activeCount));
        return build(button.material(), button.name(), button.lore(), placeholders,
                "category:" + category.name(), activeCount > 0, List.of());
    }

    public ItemStack questItem(QuestInstance quest) {
        GuiConfig config = plugin.guiConfig();
        Map<String, String> placeholders = MessageUtil.placeholders(
                "quest", quest.questName(),
                "category", quest.category().displayName(),
                "difficulty", humanDifficulty(quest.difficulty().name()),
                "reward", plugin.economyManager().format(quest.reward()),
                "status", statusText(quest.status()),
                "status-color", statusColor(quest.status()),
                "progress", String.valueOf(Math.round(quest.progressRatio() * 100)),
                "expires", expires(quest));
        List<String> objectiveLines = new ArrayList<>();
        for (QuestObjective objective : quest.objectives()) {
            String template = objective.isCompleted() ? config.objectiveLineCompleted() : config.objectiveLine();
            objectiveLines.add(MessageUtil.replace(template, MessageUtil.placeholders(
                    "objective", objective.displayName(),
                    "progress", String.valueOf(objective.displayProgress()),
                    "required", String.valueOf(objective.requiredAmount()))));
        }
        Material material = quest.status() == QuestStatus.ACTIVE
                ? config.questItemMaterial(quest.category())
                : config.completedMaterial();
        boolean glow = config.glowWhenCompleted() && quest.status() != QuestStatus.ACTIVE;
        GuiConfig.ItemText text = config.questItemText();
        return build(material, text.name(), text.lore(), placeholders,
                "quest:" + quest.instanceId(), glow, objectiveLines);
    }

    public ItemStack chainItem(QuestChain chain, QuestChainProgress progress) {
        GuiConfig config = plugin.guiConfig();
        Material icon = Material.matchMaterial(chain.icon().toUpperCase(Locale.ROOT));
        if (icon == null) {
            icon = Material.PAPER;
        }
        int stage = progress == null ? 0 : Math.min(progress.currentStage() + 1, chain.stageCount());
        String status = progress == null ? "Not started"
                : progress.status() == QuestChainProgress.ChainStatus.COMPLETED ? "Completed" : "In progress";
        Map<String, String> placeholders = MessageUtil.placeholders(
                "chain", chain.name(),
                "description", chain.description(),
                "stage", String.valueOf(stage),
                "stages", String.valueOf(chain.stageCount()),
                "status", status,
                "progress", String.valueOf(Math.round(stage * 100D / chain.stageCount())));
        GuiConfig.ItemText text = config.chainItemText();
        return build(icon, text.name(), text.lore(), placeholders,
                "chain-view:" + chain.id(), progress != null, List.of());
    }

    public ItemStack chainStageItem(QuestChain chain, int stageIndex, QuestChainProgress progress) {
        QuestChain.Stage stage = chain.stage(stageIndex);
        Material material;
        String status;
        if (progress == null) {
            material = Material.GRAY_DYE;
            status = "Locked";
        } else if (progress.status() == QuestChainProgress.ChainStatus.COMPLETED
                || stageIndex < progress.currentStage()) {
            material = Material.LIME_DYE;
            status = "Completed";
        } else if (stageIndex == progress.currentStage()) {
            material = Material.YELLOW_DYE;
            status = "In progress";
        } else {
            material = Material.GRAY_DYE;
            status = "Locked";
        }
        List<String> objectiveLines = new ArrayList<>();
        for (com.quest.quest.QuestObjectiveTemplate objective : stage.objectives()) {
            String amount = objective.minAmount() == objective.maxAmount()
                    ? String.valueOf(objective.minAmount())
                    : objective.minAmount() + "-" + objective.maxAmount();
            objectiveLines.add("&8» &7" + objective.describe() + " &8x" + amount);
        }
        Map<String, String> placeholders = MessageUtil.placeholders(
                "stage", stage.name(),
                "number", String.valueOf(stageIndex + 1),
                "reward", plugin.economyManager().format(stage.reward()),
                "status", status);
        GuiConfig.ItemText text = plugin.guiConfig().chainStageItemText();
        boolean glow = progress != null && stageIndex == progress.currentStage();
        return build(material, text.name(), text.lore(), placeholders, null, glow, objectiveLines);
    }

    public ItemStack historyItem(QuestRepository.HistoryEntry entry) {
        GuiConfig config = plugin.guiConfig();
        Map<String, String> placeholders = MessageUtil.placeholders(
                "quest", entry.questName(),
                "period", entry.period().name(),
                "reward", plugin.economyManager().format(entry.rewardAmount()),
                "status", entry.rewardStatus(),
                "date", TimeUtil.formatDateTime(entry.completedAt(), plugin.cycleService().zone()));
        GuiConfig.ItemText text = config.historyItemText();
        return build(Material.PAPER, text.name(), text.lore(), placeholders, null,
                "PAID".equals(entry.rewardStatus()), List.of());
    }

    public ItemStack statsItem(QuestRepository.PlayerStats stats, int chainsCompleted,
                               double balance, int activeDaily, int activeWeekly, Player player) {
        GuiConfig config = plugin.guiConfig();
        Map<String, String> placeholders = MessageUtil.placeholders(
                "player", player.getName(),
                "completed", String.valueOf(stats.completed()),
                "daily", String.valueOf(stats.dailyCompleted()),
                "weekly", String.valueOf(stats.weeklyCompleted()),
                "chains", String.valueOf(chainsCompleted),
                "chain-quests", String.valueOf(stats.chainCompleted()),
                "earned", plugin.economyManager().format(stats.totalEarned()),
                "balance", plugin.economyManager().format(balance),
                "active-daily", String.valueOf(activeDaily),
                "active-weekly", String.valueOf(activeWeekly));
        GuiConfig.ItemText text = config.statisticsItemText();
        return build(Material.EXPERIENCE_BOTTLE, text.name(), text.lore(), placeholders, null, false, List.of());
    }

    private ItemStack build(Material material, String name, List<String> loreTemplate,
                            Map<String, String> placeholders, String action, boolean glow,
                            List<String> objectiveLines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MessageUtil.parse(MessageUtil.replace(name, placeholders)));
        List<Component> lore = new ArrayList<>();
        for (String line : loreTemplate) {
            if (line.equals("{objectives}")) {
                for (String objectiveLine : objectiveLines) {
                    lore.add(MessageUtil.parse(objectiveLine));
                }
            } else {
                lore.add(MessageUtil.parse(MessageUtil.replace(line, placeholders)));
            }
        }
        meta.lore(lore);
        if (glow) {
            meta.setEnchantmentGlintOverride(true);
        }
        meta.getPersistentDataContainer().set(markerKey, PersistentDataType.BYTE, (byte) 1);
        if (action != null) {
            meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        }
        item.setItemMeta(meta);
        return item;
    }

    private String statusText(QuestStatus status) {
        return switch (status) {
            case ACTIVE -> "In progress";
            case COMPLETED -> "Reward pending";
            case REWARDED -> "Completed";
            case EXPIRED -> "Expired";
        };
    }

    private String statusColor(QuestStatus status) {
        return switch (status) {
            case ACTIVE -> "&e";
            case COMPLETED -> "&6";
            case REWARDED -> "&a";
            case EXPIRED -> "&7";
        };
    }

    private String humanDifficulty(String name) {
        return Character.toUpperCase(name.charAt(0)) + name.substring(1).toLowerCase(Locale.ROOT);
    }

    private String expires(QuestInstance quest) {
        if (quest.expiresAt() == null) {
            return "Never";
        }
        Duration remaining = Duration.between(Instant.now(), quest.expiresAt());
        return remaining.isNegative() ? "Expired" : TimeUtil.formatDuration(remaining);
    }

    /** Common placeholders available in every menu title and button. */
    public Map<String, String> basePlaceholders(Player player) {
        Instant now = Instant.now();
        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("player", player.getName());
        placeholders.put("time", TimeUtil.formatDuration(plugin.cycleService().daily(now).remaining(now)));
        placeholders.put("time-weekly", TimeUtil.formatDuration(plugin.cycleService().weekly(now).remaining(now)));
        placeholders.put("balance", plugin.economyManager().format(plugin.economyManager().balance(player.getUniqueId())));
        return placeholders;
    }
}
