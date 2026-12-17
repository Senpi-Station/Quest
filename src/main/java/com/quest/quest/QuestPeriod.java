package com.quest.quest;

public enum QuestPeriod {
    DAILY,
    WEEKLY,
    CHAIN;

    public boolean isTimed() {
        return this == DAILY || this == WEEKLY;
    }
}
