package com.quest.gui;

import com.quest.quest.QuestCategory;
import com.quest.quest.QuestPeriod;

import java.util.UUID;

/** Immutable description of what a menu shows. Stored in the inventory holder. */
public record GuiView(String menuId, QuestPeriod period, QuestCategory category, UUID questId, int page) {

    public static GuiView main() {
        return new GuiView("main", null, null, null, 0);
    }
}
