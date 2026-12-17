package com.quest.chains;

import java.time.Instant;
import java.util.UUID;

/**
 * Durable per-player progress through one quest chain.
 */
public record QuestChainProgress(UUID playerUuid, String chainId, int currentStage,
                                 ChainStatus status, Instant startedAt, Instant updatedAt) {

    public enum ChainStatus {
        IN_PROGRESS,
        COMPLETED
    }

    public QuestChainProgress {
        if (currentStage < 0) {
            throw new IllegalArgumentException("currentStage must be >= 0");
        }
    }

    public static QuestChainProgress start(UUID playerUuid, String chainId, Instant now) {
        return new QuestChainProgress(playerUuid, chainId, 0, ChainStatus.IN_PROGRESS, now, now);
    }

    public QuestChainProgress advance(int stages, Instant now) {
        int next = currentStage + 1;
        ChainStatus nextStatus = next >= stages ? ChainStatus.COMPLETED : ChainStatus.IN_PROGRESS;
        return new QuestChainProgress(playerUuid, chainId, next, nextStatus, startedAt, now);
    }
}
