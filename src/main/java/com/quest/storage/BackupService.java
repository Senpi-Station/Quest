package com.quest.storage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/**
 * Consistent SQLite backups. The copy runs on the database worker thread after a
 * WAL checkpoint, so no write can interleave with it.
 */
public final class BackupService {

    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final DatabaseManager database;
    private final Path databaseFile;
    private final Path backupDirectory;
    private final Logger logger;

    public BackupService(DatabaseManager database, Path databaseFile, Path backupDirectory, Logger logger) {
        this.database = database;
        this.databaseFile = databaseFile;
        this.backupDirectory = backupDirectory;
        this.logger = logger;
    }

    public CompletableFuture<Path> backupNow() {
        return database.supply(connection -> {
            try {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("PRAGMA wal_checkpoint(FULL)");
                }
                Files.createDirectories(backupDirectory);
                Path target = backupDirectory.resolve("quests-" + FILE_TIME.format(LocalDateTime.now()) + ".db");
                Files.copy(databaseFile, target, StandardCopyOption.REPLACE_EXISTING);
                logger.info("Database backup written to " + target.getFileName());
                return target;
            } catch (java.io.IOException exception) {
                throw new java.io.UncheckedIOException("Could not write database backup", exception);
            }
        });
    }

    /** Keeps the newest {@code keep} backups, deletes the rest. Returns deleted count. */
    public CompletableFuture<Integer> prune(int keep) {
        return database.supply(connection -> {
            if (!Files.isDirectory(backupDirectory)) {
                return 0;
            }
            try (var stream = Files.list(backupDirectory)) {
                List<Path> backups = stream
                        .filter(path -> path.getFileName().toString().endsWith(".db"))
                        .sorted(Comparator.comparingLong((Path path) -> path.toFile().lastModified()).reversed())
                        .toList();
                int deleted = 0;
                for (int i = Math.max(0, keep); i < backups.size(); i++) {
                    if (Files.deleteIfExists(backups.get(i))) {
                        deleted++;
                    }
                }
                return deleted;
            } catch (java.io.IOException exception) {
                throw new java.io.UncheckedIOException("Could not prune database backups", exception);
            }
        });
    }
}
