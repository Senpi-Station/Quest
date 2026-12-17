package com.quest.storage;

import com.quest.objective.ObjectiveType;
import com.quest.quest.QuestCategory;
import com.quest.quest.QuestDifficulty;
import com.quest.quest.QuestInstance;
import com.quest.quest.QuestObjective;
import com.quest.quest.QuestPeriod;
import com.quest.quest.QuestStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class QuestRepository {

    public record HistoryEntry(long id, String instanceId, String templateId, String questName,
                               QuestPeriod period, Instant completedAt, double rewardAmount,
                               String rewardStatus, String chainId) {
    }

    public record PlayerStats(int completed, int dailyCompleted, int weeklyCompleted,
                              int chainCompleted, double totalEarned) {
    }

    private final DatabaseManager database;

    public QuestRepository(DatabaseManager database) {
        this.database = database;
    }

    public CompletableFuture<Void> saveNew(QuestInstance quest) {
        return database.supply(connection -> {
            inTransaction(connection, () -> {
                insertQuest(connection, quest);
                for (QuestObjective objective : quest.objectives()) {
                    upsertObjective(connection, quest.instanceId(), objective);
                }
            });
            return null;
        });
    }

    /** Persists progress of all objectives plus the quest status. */
    public CompletableFuture<Void> saveProgress(QuestInstance quest) {
        return database.supply(connection -> {
            inTransaction(connection, () -> {
                for (QuestObjective objective : quest.objectives()) {
                    upsertObjective(connection, quest.instanceId(), objective);
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE active_quests SET status = ? WHERE instance_id = ?")) {
                    statement.setString(1, quest.status().name());
                    statement.setString(2, quest.instanceId().toString());
                    statement.executeUpdate();
                }
            });
            return null;
        });
    }

    public CompletableFuture<Void> updateStatus(UUID instanceId, QuestStatus status) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE active_quests SET status = ? WHERE instance_id = ?")) {
                statement.setString(1, status.name());
                statement.setString(2, instanceId.toString());
                statement.executeUpdate();
            }
            return null;
        });
    }

    public CompletableFuture<List<QuestInstance>> loadOpen(UUID playerUuid) {
        return database.supply(connection -> {
            List<QuestInstance> quests = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT * FROM active_quests WHERE player_uuid = ? "
                            + "AND status IN ('ACTIVE','COMPLETED','REWARDED') "
                            + "ORDER BY period, assigned_at")) {
                statement.setString(1, playerUuid.toString());
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        quests.add(mapQuest(connection, result));
                    }
                }
            }
            return quests;
        });
    }

    public CompletableFuture<Optional<QuestInstance>> find(UUID instanceId) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT * FROM active_quests WHERE instance_id = ?")) {
                statement.setString(1, instanceId.toString());
                try (ResultSet result = statement.executeQuery()) {
                    return result.next() ? Optional.of(mapQuest(connection, result)) : Optional.empty();
                }
            }
        });
    }

    public CompletableFuture<Integer> countOpen(UUID playerUuid, QuestPeriod period, String cycleId) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT COUNT(*) FROM active_quests WHERE player_uuid = ? AND period = ? AND cycle_id = ? "
                            + "AND status IN ('ACTIVE','COMPLETED','REWARDED')")) {
                statement.setString(1, playerUuid.toString());
                statement.setString(2, period.name());
                statement.setString(3, cycleId);
                try (ResultSet result = statement.executeQuery()) {
                    return result.next() ? result.getInt(1) : 0;
                }
            }
        });
    }

    /** Marks quests of older cycles as EXPIRED (whatever their current status). */
    public CompletableFuture<Integer> expireOtherCycles(UUID playerUuid, QuestPeriod period, String currentCycle) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE active_quests SET status = 'EXPIRED' WHERE player_uuid = ? AND period = ? "
                            + "AND cycle_id <> ? AND status <> 'EXPIRED'")) {
                statement.setString(1, playerUuid.toString());
                statement.setString(2, period.name());
                statement.setString(3, currentCycle);
                return statement.executeUpdate();
            }
        });
    }

    /** Admin reset: expires every timed quest of the player. */
    public CompletableFuture<Integer> expireAllTimed(UUID playerUuid) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE active_quests SET status = 'EXPIRED' WHERE player_uuid = ? "
                            + "AND period IN ('DAILY','WEEKLY') AND status <> 'EXPIRED'")) {
                statement.setString(1, playerUuid.toString());
                return statement.executeUpdate();
            }
        });
    }

    /** Admin regenerate: removes every timed quest of the player (objectives cascade). */
    public CompletableFuture<Integer> deleteTimed(UUID playerUuid) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM active_quests WHERE player_uuid = ? AND period IN ('DAILY','WEEKLY')")) {
                statement.setString(1, playerUuid.toString());
                return statement.executeUpdate();
            }
        });
    }

    public CompletableFuture<Integer> delete(UUID instanceId) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM active_quests WHERE instance_id = ?")) {
                statement.setString(1, instanceId.toString());
                return statement.executeUpdate();
            }
        });
    }

    /** Deletes expired rows (their objectives cascade) older than the given instant. */
    public CompletableFuture<Integer> purgeExpired(Instant olderThan) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM active_quests WHERE status = 'EXPIRED' AND assigned_at < ?")) {
                statement.setLong(1, olderThan.toEpochMilli());
                return statement.executeUpdate();
            }
        });
    }

    public CompletableFuture<Long> addHistory(QuestInstance quest, Instant completedAt, String rewardStatus) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO quest_history(instance_id, player_uuid, template_id, quest_name, period, "
                            + "completed_at, reward_amount, reward_status, chain_id) VALUES(?,?,?,?,?,?,?,?,?)",
                    PreparedStatement.RETURN_GENERATED_KEYS)) {
                statement.setString(1, quest.instanceId().toString());
                statement.setString(2, quest.playerUuid().toString());
                statement.setString(3, quest.templateId());
                statement.setString(4, quest.questName());
                statement.setString(5, quest.period().name());
                statement.setLong(6, completedAt.toEpochMilli());
                statement.setDouble(7, quest.reward());
                statement.setString(8, rewardStatus);
                statement.setString(9, quest.chainId());
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    return keys.next() ? keys.getLong(1) : -1L;
                }
            }
        });
    }

    public CompletableFuture<Void> updateHistoryRewardStatus(UUID instanceId, String status) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "UPDATE quest_history SET reward_status = ? WHERE instance_id = ?")) {
                statement.setString(1, status);
                statement.setString(2, instanceId.toString());
                statement.executeUpdate();
            }
            return null;
        });
    }

    public CompletableFuture<List<HistoryEntry>> history(UUID playerUuid, int offset, int limit) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT * FROM quest_history WHERE player_uuid = ? ORDER BY completed_at DESC LIMIT ? OFFSET ?")) {
                statement.setString(1, playerUuid.toString());
                statement.setInt(2, limit);
                statement.setInt(3, offset);
                try (ResultSet result = statement.executeQuery()) {
                    List<HistoryEntry> entries = new ArrayList<>();
                    while (result.next()) {
                        entries.add(new HistoryEntry(
                                result.getLong("id"),
                                result.getString("instance_id"),
                                result.getString("template_id"),
                                result.getString("quest_name"),
                                QuestPeriod.valueOf(result.getString("period")),
                                Instant.ofEpochMilli(result.getLong("completed_at")),
                                result.getDouble("reward_amount"),
                                result.getString("reward_status"),
                                result.getString("chain_id")));
                    }
                    return entries;
                }
            }
        });
    }

    public CompletableFuture<Integer> historyCount(UUID playerUuid) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT COUNT(*) FROM quest_history WHERE player_uuid = ?")) {
                statement.setString(1, playerUuid.toString());
                try (ResultSet result = statement.executeQuery()) {
                    return result.next() ? result.getInt(1) : 0;
                }
            }
        });
    }

    public CompletableFuture<Set<String>> recentTemplateIds(UUID playerUuid, Instant since, int limit) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT template_id FROM quest_history WHERE player_uuid = ? AND completed_at >= ? "
                            + "ORDER BY completed_at DESC LIMIT ?")) {
                statement.setString(1, playerUuid.toString());
                statement.setLong(2, since.toEpochMilli());
                statement.setInt(3, limit);
                try (ResultSet result = statement.executeQuery()) {
                    Set<String> ids = new LinkedHashSet<>();
                    while (result.next()) {
                        ids.add(result.getString(1));
                    }
                    return ids;
                }
            }
        });
    }

    public CompletableFuture<PlayerStats> stats(UUID playerUuid) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT COUNT(*) AS total, "
                            + "SUM(CASE WHEN period = 'DAILY' THEN 1 ELSE 0 END) AS daily, "
                            + "SUM(CASE WHEN period = 'WEEKLY' THEN 1 ELSE 0 END) AS weekly, "
                            + "SUM(CASE WHEN period = 'CHAIN' THEN 1 ELSE 0 END) AS chain, "
                            + "COALESCE(SUM(CASE WHEN reward_status = 'PAID' THEN reward_amount ELSE 0 END), 0) AS earned "
                            + "FROM quest_history WHERE player_uuid = ?")) {
                statement.setString(1, playerUuid.toString());
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) {
                        return new PlayerStats(0, 0, 0, 0, 0);
                    }
                    return new PlayerStats(result.getInt("total"), result.getInt("daily"),
                            result.getInt("weekly"), result.getInt("chain"), result.getDouble("earned"));
                }
            }
        });
    }

    private void insertQuest(Connection connection, QuestInstance quest) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO active_quests(instance_id, player_uuid, template_id, quest_name, category, "
                        + "difficulty, period, cycle_id, reward_amount, assigned_at, expires_at, status, "
                        + "chain_id, chain_stage) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
            statement.setString(1, quest.instanceId().toString());
            statement.setString(2, quest.playerUuid().toString());
            statement.setString(3, quest.templateId());
            statement.setString(4, quest.questName());
            statement.setString(5, quest.category().name());
            statement.setString(6, quest.difficulty().name());
            statement.setString(7, quest.period().name());
            statement.setString(8, quest.cycleId());
            statement.setDouble(9, quest.reward());
            statement.setLong(10, quest.assignedAt().toEpochMilli());
            if (quest.expiresAt() == null) {
                statement.setObject(11, null);
            } else {
                statement.setLong(11, quest.expiresAt().toEpochMilli());
            }
            statement.setString(12, quest.status().name());
            statement.setString(13, quest.chainId());
            statement.setInt(14, quest.chainStage());
            statement.executeUpdate();
        }
    }

    private void upsertObjective(Connection connection, UUID instanceId, QuestObjective objective) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO quest_objectives(instance_id, objective_id, objective_type, targets, world, "
                        + "display_name, progress, required_amount, completed) VALUES(?,?,?,?,?,?,?,?,?) "
                        + "ON CONFLICT(instance_id, objective_id) DO UPDATE SET progress=excluded.progress, "
                        + "required_amount=excluded.required_amount, completed=excluded.completed")) {
            statement.setString(1, instanceId.toString());
            statement.setString(2, objective.objectiveId());
            statement.setString(3, objective.type().name());
            statement.setString(4, String.join(",", objective.targets()));
            statement.setString(5, objective.world());
            statement.setString(6, objective.displayName());
            statement.setDouble(7, objective.progress());
            statement.setInt(8, objective.requiredAmount());
            statement.setInt(9, objective.isCompleted() ? 1 : 0);
            statement.executeUpdate();
        }
    }

    private QuestInstance mapQuest(Connection connection, ResultSet result) throws SQLException {
        UUID instanceId = UUID.fromString(result.getString("instance_id"));
        Object expiresRaw = result.getObject("expires_at");
        Instant expiresAt = expiresRaw == null ? null : Instant.ofEpochMilli(((Number) expiresRaw).longValue());
        List<QuestObjective> objectives = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT * FROM quest_objectives WHERE instance_id = ? ORDER BY rowid")) {
            statement.setString(1, instanceId.toString());
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    String targets = rows.getString("targets");
                    List<String> targetList = targets == null || targets.isBlank()
                            ? List.of() : Arrays.asList(targets.split(","));
                    objectives.add(new QuestObjective(
                            rows.getString("objective_id"),
                            ObjectiveType.valueOf(rows.getString("objective_type")),
                            targetList,
                            rows.getInt("required_amount"),
                            rows.getString("display_name"),
                            rows.getString("world"),
                            rows.getDouble("progress"),
                            rows.getInt("completed") == 1));
                }
            }
        }
        return new QuestInstance(
                instanceId,
                UUID.fromString(result.getString("player_uuid")),
                result.getString("template_id"),
                result.getString("quest_name"),
                QuestCategory.valueOf(result.getString("category")),
                QuestDifficulty.valueOf(result.getString("difficulty")),
                QuestPeriod.valueOf(result.getString("period")),
                result.getString("cycle_id"),
                result.getDouble("reward_amount"),
                Instant.ofEpochMilli(result.getLong("assigned_at")),
                expiresAt,
                QuestStatus.valueOf(result.getString("status")),
                objectives,
                result.getString("chain_id"),
                result.getInt("chain_stage"));
    }

    @FunctionalInterface
    private interface SqlWork {
        void run() throws SQLException;
    }

    private void inTransaction(Connection connection, SqlWork work) throws SQLException {
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            work.run();
            connection.commit();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }
}
