package com.quest.economy;

import java.util.EnumSet;
import java.util.Set;

/**
 * Durable reward transaction states.
 *
 * <pre>
 * PENDING ──▶ PROCESSING ──▶ PAID
 *    │            │
 *    │            ├──▶ FAILED ──▶ PENDING (explicit admin retry)
 *    │            │        └──▶ NEEDS_RECONCILIATION
 *    └────────────┴──▶ NEEDS_RECONCILIATION ──▶ PAID / FAILED (admin decision)
 * </pre>
 *
 * PAID is terminal. An uncertain payment is never retried automatically.
 */
public enum TransactionStatus {
    PENDING,
    PROCESSING,
    PAID,
    FAILED,
    NEEDS_RECONCILIATION;

    public Set<TransactionStatus> allowedNext() {
        return switch (this) {
            case PENDING -> EnumSet.of(PROCESSING, FAILED, NEEDS_RECONCILIATION);
            case PROCESSING -> EnumSet.of(PAID, FAILED, NEEDS_RECONCILIATION);
            case FAILED -> EnumSet.of(PENDING, PAID, NEEDS_RECONCILIATION);
            case NEEDS_RECONCILIATION -> EnumSet.of(PAID, FAILED);
            case PAID -> EnumSet.noneOf(TransactionStatus.class);
        };
    }

    public boolean canTransitionTo(TransactionStatus next) {
        return allowedNext().contains(next);
    }

    public boolean isTerminal() {
        return this == PAID;
    }
}
