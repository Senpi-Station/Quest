package com.quest.gui;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/**
 * Marks an inventory as a Quest menu. The view keeps the menu state across
 * refreshes and clicks; the holder is the only trusted identity of the GUI.
 */
public final class QuestMenuHolder implements InventoryHolder {

    private final GuiView view;
    private Inventory inventory;

    public QuestMenuHolder(GuiView view) {
        this.view = view;
    }

    public GuiView view() {
        return view;
    }

    public void inventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
