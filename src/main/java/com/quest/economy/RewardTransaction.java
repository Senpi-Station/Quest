package com.quest.economy;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One money reward payment attempt for one quest instance. Exactly one transaction
 * row exists per quest instance (enforced by a unique index), so a quest can never
 * be paid twice through this table.
 */
public record RewardTransaction(
        String transactionId,
        UUID playerUuid,
        UUID questInstanceId,
        double amount,
        String currency,
        TransactionStatus status,
        Instant createdAt,
        Instant updatedAt,
        String providerResponse) {

    public RewardTransaction {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(playerUuid, "playerUuid");
        Objects.requireNonNull(questInstanceId, "questInstanceId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        if (Double.isNaN(amount) || Double.isInfinite(amount) || amount < 0) {
            throw new IllegalArgumentException("reward amount must be a finite number >= 0 (got " + amount + ")");
        }
        currency = currency == null || currency.isBlank() ? "USD" : currency;
        updatedAt = updatedAt == null ? createdAt : updatedAt;
    }

    public static RewardTransaction pending(UUID playerUuid, UUID questInstanceId, double amount,
                                            String currency, Instant now) {
        return new RewardTransaction(UUID.randomUUID().toString(), playerUuid, questInstanceId,
                amount, currency, TransactionStatus.PENDING, now, now, null);
    }

    /** Returns a copy in the next state, or throws when the transition is not allowed. */
    public RewardTransaction transition(TransactionStatus next, String response, Instant now) {
        if (!status.canTransitionTo(next)) {
            throw new IllegalStateException("Illegal reward transaction transition " + status + " -> " + next
                    + " for " + transactionId);
        }
        return new RewardTransaction(transactionId, playerUuid, questInstanceId, amount, currency,
                next, createdAt, now, response);
    }
}
