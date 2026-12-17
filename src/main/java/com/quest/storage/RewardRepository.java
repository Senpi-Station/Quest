package com.quest.storage;

import com.quest.economy.RewardTransaction;
import com.quest.economy.TransactionStatus;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class RewardRepository {

    private final DatabaseManager database;

    public RewardRepository(DatabaseManager database) {
        this.database = database;
    }

    /**
     * Inserts the transaction if no row exists for the quest instance.
     * Returns true when a new row was created, false when the quest already has one
     * (the idempotency guard against double payment).
     */
    public CompletableFuture<Boolean> createIfAbsent(RewardTransaction transaction) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO reward_transactions(transaction_id, player_uuid, quest_instance_id, amount, currency, "
                            + "status, created_at, updated_at, provider_response) VALUES(?,?,?,?,?,?,?,?,?) "
                            + "ON CONFLICT(quest_instance_id) DO NOTHING")) {
                bind(statement, transaction);
                return statement.executeUpdate() > 0;
            }
        });
    }

    public CompletableFuture<Void> update(RewardTransaction transaction) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE reward_transactions SET status=?, updated_at=?, provider_response=? "
                            + "WHERE transaction_id=?")) {
                statement.setString(1, transaction.status().name());
                statement.setLong(2, transaction.updatedAt().toEpochMilli());
                statement.setString(3, transaction.providerResponse());
                statement.setString(4, transaction.transactionId());
                statement.executeUpdate();
            }
            return null;
        });
    }

    public CompletableFuture<Optional<RewardTransaction>> find(String transactionId) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT * FROM reward_transactions WHERE transaction_id = ?")) {
                statement.setString(1, transactionId);
                try (ResultSet result = statement.executeQuery()) {
                    return result.next() ? Optional.of(map(result)) : Optional.empty();
                }
            }
        });
    }

    public CompletableFuture<Optional<RewardTransaction>> findByQuest(UUID questInstanceId) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT * FROM reward_transactions WHERE quest_instance_id = ?")) {
                statement.setString(1, questInstanceId.toString());
                try (ResultSet result = statement.executeQuery()) {
                    return result.next() ? Optional.of(map(result)) : Optional.empty();
                }
            }
        });
    }

    public CompletableFuture<List<RewardTransaction>> byPlayer(UUID playerUuid, int limit) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT * FROM reward_transactions WHERE player_uuid = ? ORDER BY created_at DESC LIMIT ?")) {
                statement.setString(1, playerUuid.toString());
                statement.setInt(2, limit);
                try (ResultSet result = statement.executeQuery()) {
                    List<RewardTransaction> transactions = new ArrayList<>();
                    while (result.next()) {
                        transactions.add(map(result));
                    }
                    return transactions;
                }
            }
        });
    }

    public CompletableFuture<List<RewardTransaction>> pendingFor(UUID playerUuid) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT * FROM reward_transactions WHERE player_uuid = ? AND status = 'PENDING' "
                            + "ORDER BY created_at ASC")) {
                statement.setString(1, playerUuid.toString());
                try (ResultSet result = statement.executeQuery()) {
                    List<RewardTransaction> transactions = new ArrayList<>();
                    while (result.next()) {
                        transactions.add(map(result));
                    }
                    return transactions;
                }
            }
        });
    }

    public CompletableFuture<List<RewardTransaction>> uncertain() {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT * FROM reward_transactions WHERE status IN ('PENDING','PROCESSING','NEEDS_RECONCILIATION') "
                            + "ORDER BY created_at ASC")) {
                try (ResultSet result = statement.executeQuery()) {
                    List<RewardTransaction> transactions = new ArrayList<>();
                    while (result.next()) {
                        transactions.add(map(result));
                    }
                    return transactions;
                }
            }
        });
    }

    /**
     * After a crash a PROCESSING row may describe a payment that was or was not
     * delivered. It is moved to NEEDS_RECONCILIATION and never retried automatically.
     * PENDING rows are untouched: no deposit was ever attempted for them, so they are
     * safely retried when the player joins.
     */
    public CompletableFuture<Integer> flagUncertainOnStartup(Instant now) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE reward_transactions SET status = 'NEEDS_RECONCILIATION', updated_at = ?, "
                            + "provider_response = COALESCE(provider_response, '') "
                            + "|| ' | payment state unknown after server restart; verify in economy logs' "
                            + "WHERE status = 'PROCESSING'")) {
                statement.setLong(1, now.toEpochMilli());
                return statement.executeUpdate();
            }
        });
    }

    private void bind(PreparedStatement statement, RewardTransaction transaction) throws java.sql.SQLException {
        statement.setString(1, transaction.transactionId());
        statement.setString(2, transaction.playerUuid().toString());
        statement.setString(3, transaction.questInstanceId().toString());
        statement.setDouble(4, transaction.amount());
        statement.setString(5, transaction.currency());
        statement.setString(6, transaction.status().name());
        statement.setLong(7, transaction.createdAt().toEpochMilli());
        statement.setLong(8, transaction.updatedAt().toEpochMilli());
        statement.setString(9, transaction.providerResponse());
    }

    private RewardTransaction map(ResultSet result) throws java.sql.SQLException {
        return new RewardTransaction(
                result.getString("transaction_id"),
                UUID.fromString(result.getString("player_uuid")),
                UUID.fromString(result.getString("quest_instance_id")),
                result.getDouble("amount"),
                result.getString("currency"),
                TransactionStatus.valueOf(result.getString("status")),
                Instant.ofEpochMilli(result.getLong("created_at")),
                Instant.ofEpochMilli(result.getLong("updated_at")),
                result.getString("provider_response"));
    }
}
