package com.quest.quest;

public enum QuestStatus {
    /** Objectives still in progress (or partially done). */
    ACTIVE,
    /** Every objective is done, the money reward has not been paid yet. */
    COMPLETED,
    /** The money reward was paid successfully. */
    REWARDED,
    /** The cycle ended before the quest was finished. */
    EXPIRED;

    public boolean isOpen() {
        return this == ACTIVE || this == COMPLETED;
    }
}
