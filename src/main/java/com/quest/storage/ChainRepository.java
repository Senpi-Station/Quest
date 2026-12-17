package com.quest.storage;

import com.quest.chains.QuestChainProgress;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class ChainRepository {

    private final DatabaseManager database;

    public ChainRepository(DatabaseManager database) {
        this.database = database;
    }

    public CompletableFuture<List<QuestChainProgress>> loadAll(UUID playerUuid) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT player_uuid, chain_id, current_stage, status, started_at, updated_at "
                            + "FROM quest_chains WHERE player_uuid = ?")) {
                statement.setString(1, playerUuid.toString());
                try (ResultSet result = statement.executeQuery()) {
                    List<QuestChainProgress> progress = new ArrayList<>();
                    while (result.next()) {
                        progress.add(map(result));
                    }
                    return progress;
                }
            }
        });
    }

    public CompletableFuture<Optional<QuestChainProgress>> find(UUID playerUuid, String chainId) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT player_uuid, chain_id, current_stage, status, started_at, updated_at "
                            + "FROM quest_chains WHERE player_uuid = ? AND chain_id = ?")) {
                statement.setString(1, playerUuid.toString());
                statement.setString(2, chainId);
                try (ResultSet result = statement.executeQuery()) {
                    return result.next() ? Optional.of(map(result)) : Optional.empty();
                }
            }
        });
    }

    public CompletableFuture<Void> save(QuestChainProgress progress) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO quest_chains(player_uuid, chain_id, current_stage, status, started_at, updated_at) "
                            + "VALUES(?,?,?,?,?,?) ON CONFLICT(player_uuid, chain_id) DO UPDATE SET "
                            + "current_stage=excluded.current_stage, status=excluded.status, updated_at=excluded.updated_at")) {
                statement.setString(1, progress.playerUuid().toString());
                statement.setString(2, progress.chainId());
                statement.setInt(3, progress.currentStage());
                statement.setString(4, progress.status().name());
                statement.setLong(5, progress.startedAt().toEpochMilli());
                statement.setLong(6, progress.updatedAt().toEpochMilli());
                statement.executeUpdate();
            }
            return null;
        });
    }

    private QuestChainProgress map(ResultSet result) throws java.sql.SQLException {
        return new QuestChainProgress(
                UUID.fromString(result.getString("player_uuid")),
                result.getString("chain_id"),
                result.getInt("current_stage"),
                QuestChainProgress.ChainStatus.valueOf(result.getString("status")),
                Instant.ofEpochMilli(result.getLong("started_at")),
                Instant.ofEpochMilli(result.getLong("updated_at")));
    }
}
