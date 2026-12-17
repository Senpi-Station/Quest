package com.quest.gui;

import com.quest.QuestPlugin;
import com.quest.chains.QuestChain;
import com.quest.chains.QuestChainProgress;
import com.quest.config.GuiConfig;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stages of one chain with their status and rewards. */
public final class ChainDetailMenu extends QuestMenu {

    private final QuestChain chain;
    private final QuestChainProgress progress;

    public ChainDetailMenu(QuestPlugin plugin, GuiView view, QuestChain chain, QuestChainProgress progress) {
        super(plugin, view);
        this.chain = chain;
        this.progress = progress;
    }

    @Override
    public String menuId() {
        return "chain-detail";
    }

    @Override
    protected Map<String, String> titlePlaceholders(Player player) {
        Map<String, String> placeholders = new LinkedHashMap<>(super.titlePlaceholders(player));
        placeholders.put("chain", chain.name());
        placeholders.put("description", chain.description());
        placeholders.put("stages", String.valueOf(chain.stageCount()));
        placeholders.put("stage", String.valueOf(progress == null ? 0
                : Math.min(progress.currentStage() + 1, chain.stageCount())));
        placeholders.put("status", progress == null ? "Not started"
                : progress.status() == QuestChainProgress.ChainStatus.COMPLETED ? "Completed" : "In progress");
        return placeholders;
    }

    @Override
    public void render(Inventory inventory, Player player) {
        GuiConfig.Menu layout = layout();
        Map<String, String> placeholders = titlePlaceholders(player);
        List<Integer> slots = layout.itemSlots();
        for (int i = 0; i < chain.stageCount() && i < slots.size(); i++) {
            inventory.setItem(slots.get(i), plugin.guiItemFactory().chainStageItem(chain, i, progress));
        }
        placeAction(inventory, layout, "start", "chain-start:" + chain.id(), placeholders);
        placeAction(inventory, layout, "back", "open-chains", placeholders);
        placeAction(inventory, layout, "close", "close", placeholders);
        decorate(inventory, layout);
    }
}
