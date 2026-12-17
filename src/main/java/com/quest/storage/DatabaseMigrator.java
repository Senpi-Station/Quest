package com.quest.storage;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Logger;

/**
 * Sequential schema migrations tracked with SQLite's {@code user_version}.
 * Each migration runs in a transaction; a failed migration is rolled back and
 * the database stays at its previous version.
 */
public final class DatabaseMigrator {

    public static final int LATEST_VERSION = 1;

    @FunctionalInterface
    private interface Migration {
        void apply(Connection connection) throws SQLException;
    }

    private final Logger logger;

    public DatabaseMigrator(Logger logger) {
        this.logger = logger;
    }

    public void migrate(Connection connection) throws SQLException {
        int current = currentVersion(connection);
        if (current > LATEST_VERSION) {
            throw new SQLException("Database schema version " + current
                    + " is newer than this plugin supports (" + LATEST_VERSION + "). Update the plugin.");
        }
        if (current < 1) {
            apply(connection, 1, this::migrationV1);
        }
        if (currentVersion(connection) != LATEST_VERSION) {
            throw new SQLException("Database migration did not reach schema version " + LATEST_VERSION);
        }
        if (current < LATEST_VERSION) {
            logger.info("Database migrated from schema version " + current + " to " + LATEST_VERSION);
        }
    }

    private int currentVersion(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("PRAGMA user_version")) {
            return result.next() ? result.getInt(1) : 0;
        }
    }

    private void apply(Connection connection, int version, Migration migration) throws SQLException {
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            migration.apply(connection);
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA user_version = " + version);
            }
            connection.commit();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }

    private void migrationV1(Connection connection) throws SQLException {
        execute(connection,
                "CREATE TABLE database_metadata ("
                        + "key TEXT PRIMARY KEY, "
                        + "value TEXT NOT NULL)",
                "INSERT INTO database_metadata(key, value) VALUES ('schema_version', '1')",
                "CREATE TABLE players ("
                        + "uuid TEXT PRIMARY KEY, "
                        + "name TEXT, "
                        + "first_joined INTEGER NOT NULL, "
                        + "last_seen INTEGER NOT NULL)",
                "CREATE TABLE active_quests ("
                        + "instance_id TEXT PRIMARY KEY, "
                        + "player_uuid TEXT NOT NULL REFERENCES players(uuid) ON DELETE CASCADE, "
                        + "template_id TEXT NOT NULL, "
                        + "quest_name TEXT NOT NULL, "
                        + "category TEXT NOT NULL, "
                        + "difficulty TEXT NOT NULL, "
                        + "period TEXT NOT NULL, "
                        + "cycle_id TEXT NOT NULL, "
                        + "reward_amount REAL NOT NULL DEFAULT 0, "
                        + "assigned_at INTEGER NOT NULL, "
                        + "expires_at INTEGER, "
                        + "status TEXT NOT NULL, "
                        + "chain_id TEXT, "
                        + "chain_stage INTEGER NOT NULL DEFAULT -1)",
                "CREATE INDEX idx_active_quests_player_period ON active_quests(player_uuid, period, cycle_id)",
                "CREATE INDEX idx_active_quests_player_status ON active_quests(player_uuid, status)",
                "CREATE TABLE quest_objectives ("
                        + "instance_id TEXT NOT NULL REFERENCES active_quests(instance_id) ON DELETE CASCADE, "
                        + "objective_id TEXT NOT NULL, "
                        + "objective_type TEXT NOT NULL, "
                        + "targets TEXT NOT NULL, "
                        + "world TEXT, "
                        + "display_name TEXT NOT NULL, "
                        + "progress REAL NOT NULL DEFAULT 0, "
                        + "required_amount INTEGER NOT NULL, "
                        + "completed INTEGER NOT NULL DEFAULT 0, "
                        + "PRIMARY KEY (instance_id, objective_id))",
                "CREATE TABLE quest_history ("
                        + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                        + "instance_id TEXT, "
                        + "player_uuid TEXT NOT NULL, "
                        + "template_id TEXT NOT NULL, "
                        + "quest_name TEXT NOT NULL, "
                        + "period TEXT NOT NULL, "
                        + "completed_at INTEGER NOT NULL, "
                        + "reward_amount REAL NOT NULL, "
                        + "reward_status TEXT NOT NULL, "
                        + "chain_id TEXT)",
                "CREATE INDEX idx_history_player ON quest_history(player_uuid, completed_at DESC)",
                "CREATE INDEX idx_history_instance ON quest_history(instance_id)",
                "CREATE TABLE quest_chains ("
                        + "player_uuid TEXT NOT NULL, "
                        + "chain_id TEXT NOT NULL, "
                        + "current_stage INTEGER NOT NULL DEFAULT 0, "
                        + "status TEXT NOT NULL, "
                        + "started_at INTEGER NOT NULL, "
                        + "updated_at INTEGER NOT NULL, "
                        + "PRIMARY KEY (player_uuid, chain_id))",
                "CREATE TABLE reward_transactions ("
                        + "transaction_id TEXT PRIMARY KEY, "
                        + "player_uuid TEXT NOT NULL, "
                        + "quest_instance_id TEXT NOT NULL, "
                        + "amount REAL NOT NULL, "
                        + "currency TEXT NOT NULL, "
                        + "status TEXT NOT NULL, "
                        + "created_at INTEGER NOT NULL, "
                        + "updated_at INTEGER NOT NULL, "
                        + "provider_response TEXT)",
                "CREATE UNIQUE INDEX uq_reward_quest ON reward_transactions(quest_instance_id)",
                "CREATE INDEX idx_reward_player ON reward_transactions(player_uuid, created_at DESC)",
                "CREATE INDEX idx_reward_status ON reward_transactions(status)");
    }

    private void execute(Connection connection, String... statements) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
    }
}
