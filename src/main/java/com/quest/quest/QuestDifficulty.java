package com.quest.quest;

public enum QuestDifficulty {
    EASY(1.0),
    NORMAL(1.35),
    HARD(1.8),
    EPIC(2.5);

    private final double rewardMultiplier;

    QuestDifficulty(double rewardMultiplier) {
        this.rewardMultiplier = rewardMultiplier;
    }

    public double rewardMultiplier() {
        return rewardMultiplier;
    }
}
