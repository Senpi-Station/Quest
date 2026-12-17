package com.quest.storage;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class PlayerRepository {

    public record PlayerRow(UUID uuid, String name, Instant firstJoined, Instant lastSeen) {
    }

    private final DatabaseManager database;

    public PlayerRepository(DatabaseManager database) {
        this.database = database;
    }

    public CompletableFuture<Void> touch(UUID uuid, String name, Instant now) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO players(uuid, name, first_joined, last_seen) VALUES(?,?,?,?) "
                            + "ON CONFLICT(uuid) DO UPDATE SET name=excluded.name, last_seen=excluded.last_seen")) {
                statement.setString(1, uuid.toString());
                statement.setString(2, name);
                statement.setLong(3, now.toEpochMilli());
                statement.setLong(4, now.toEpochMilli());
                statement.executeUpdate();
            }
            return null;
        });
    }

    public CompletableFuture<Optional<PlayerRow>> find(UUID uuid) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT uuid, name, first_joined, last_seen FROM players WHERE uuid = ?")) {
                statement.setString(1, uuid.toString());
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) {
                        return Optional.empty();
                    }
                    return Optional.of(new PlayerRow(
                            UUID.fromString(result.getString("uuid")),
                            result.getString("name"),
                            Instant.ofEpochMilli(result.getLong("first_joined")),
                            Instant.ofEpochMilli(result.getLong("last_seen"))));
                }
            }
        });
    }

    public CompletableFuture<Optional<UUID>> findUuidByName(String name) {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT uuid FROM players WHERE name = ? COLLATE NOCASE ORDER BY last_seen DESC LIMIT 1")) {
                statement.setString(1, name);
                try (ResultSet result = statement.executeQuery()) {
                    return result.next() ? Optional.of(UUID.fromString(result.getString(1))) : Optional.empty();
                }
            }
        });
    }

    public CompletableFuture<List<UUID>> allUuids() {
        return database.supply(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT uuid FROM players");
                 ResultSet result = statement.executeQuery()) {
                List<UUID> uuids = new java.util.ArrayList<>();
                while (result.next()) {
                    uuids.add(UUID.fromString(result.getString(1)));
                }
                return uuids;
            }
        });
    }
}
