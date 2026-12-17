package com.quest.economy;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RewardTransactionTest {

    private RewardTransaction pending() {
        return RewardTransaction.pending(UUID.randomUUID(), UUID.randomUUID(), 250.5, "USD", Instant.now());
    }

    @Test
    void happyPathTransitionsAreAllowed() {
        RewardTransaction pending = pending();
        RewardTransaction processing = pending.transition(TransactionStatus.PROCESSING, "started", Instant.now());
        RewardTransaction paid = processing.transition(TransactionStatus.PAID, "ok", Instant.now());
        assertEquals(TransactionStatus.PAID, paid.status());
        assertTrue(paid.status().isTerminal());
        assertEquals(pending.amount(), paid.amount());
        assertEquals(pending.transactionId(), paid.transactionId());
    }

    @Test
    void paidIsTerminal() {
        RewardTransaction paid = pending()
                .transition(TransactionStatus.PROCESSING, "started", Instant.now())
                .transition(TransactionStatus.PAID, "ok", Instant.now());
        assertThrows(IllegalStateException.class,
                () -> paid.transition(TransactionStatus.FAILED, "retry", Instant.now()));
        assertTrue(TransactionStatus.PAID.allowedNext().isEmpty());
    }

    @Test
    void pendingCannotJumpStraightToPaid() {
        assertThrows(IllegalStateException.class,
                () -> pending().transition(TransactionStatus.PAID, "cheat", Instant.now()));
    }

    @Test
    void uncertainPaymentCanOnlyBeResolvedToPaidOrFailed() {
        assertEquals(java.util.Set.of(TransactionStatus.PAID, TransactionStatus.FAILED),
                TransactionStatus.NEEDS_RECONCILIATION.allowedNext());
        assertFalse(TransactionStatus.NEEDS_RECONCILIATION.canTransitionTo(TransactionStatus.PENDING));
    }

    @Test
    void failedCanBeRetriedExplicitly() {
        RewardTransaction failed = pending().transition(TransactionStatus.FAILED, "no economy", Instant.now());
        assertEquals(TransactionStatus.PENDING,
                failed.transition(TransactionStatus.PENDING, "admin retry", Instant.now()).status());
    }

    @Test
    void amountMustBeFiniteAndNonNegative() {
        assertThrows(IllegalArgumentException.class, () -> RewardTransaction.pending(
                UUID.randomUUID(), UUID.randomUUID(), -1, "USD", Instant.now()));
        assertThrows(IllegalArgumentException.class, () -> RewardTransaction.pending(
                UUID.randomUUID(), UUID.randomUUID(), Double.NaN, "USD", Instant.now()));
    }
}
