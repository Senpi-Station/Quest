package com.quest.storage;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Owns the single SQLite connection. Every runtime database operation runs on one
 * dedicated worker thread (SQLite serializes writes anyway, and this guarantees the
 * connection is never used concurrently), and results are delivered through
 * {@link CompletableFuture}. Bukkit APIs are never touched here.
 */
public final class DatabaseManager implements AutoCloseable {

    @FunctionalInterface
    public interface SqlFunction<T> {
        T apply(Connection connection) throws SQLException;
    }

    private final java.nio.file.Path databaseFile;
    private final String jdbcUrl;
    private final Logger logger;
    private final ExecutorService executor;
    private final Object lock = new Object();
    private Connection connection;
    private volatile boolean closed;

    public DatabaseManager(java.nio.file.Path databaseFile, Logger logger) {
        this.databaseFile = databaseFile;
        this.jdbcUrl = "jdbc:sqlite:" + databaseFile.toAbsolutePath();
        this.logger = logger;
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "Quest-Database");
            thread.setDaemon(true);
            return thread;
        };
        this.executor = Executors.newSingleThreadExecutor(factory);
    }

    /** Opens the database and runs migrations. Called once during startup. */
    public void open() throws SQLException {
        connection = java.sql.DriverManager.getConnection(jdbcUrl);
        try (var statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA foreign_keys=ON");
            statement.execute("PRAGMA busy_timeout=5000");
            statement.execute("PRAGMA synchronous=NORMAL");
            statement.execute("PRAGMA wal_checkpoint(FULL)");
        }
        int version = userVersion(connection);
        if (version > 0 && version < DatabaseMigrator.LATEST_VERSION) {
            java.nio.file.Path backup = databaseFile.resolveSibling(databaseFile.getFileName()
                    + ".pre-v" + version + "-" + System.currentTimeMillis() + ".bak");
            try {
                java.nio.file.Files.copy(databaseFile, backup);
                logger.info("Backed up the database to " + backup.getFileName() + " before migrating.");
            } catch (java.io.IOException exception) {
                throw new SQLException("Could not back up the database before migration", exception);
            }
        }
        new DatabaseMigrator(logger).migrate(connection);
    }

    private static int userVersion(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
             var result = statement.executeQuery("PRAGMA user_version")) {
            return result.next() ? result.getInt(1) : 0;
        }
    }

    public <T> CompletableFuture<T> supply(SqlFunction<T> function) {
        CompletableFuture<T> future = new CompletableFuture<>();
        if (closed) {
            future.completeExceptionally(new IllegalStateException("database is closed"));
            return future;
        }
        executor.execute(() -> {
            try {
                T result;
                synchronized (lock) {
                    result = function.apply(connection);
                }
                future.complete(result);
            } catch (Throwable throwable) {
                future.completeExceptionally(throwable);
            }
        });
        return future;
    }

    public static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    /**
     * Flushes queued work and closes the connection. Safe to call once on shutdown.
     */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            executor.submit(() -> {
            }).get(15, TimeUnit.SECONDS);
        } catch (Exception exception) {
            logger.log(Level.WARNING, "Timed out waiting for database tasks to finish", exception);
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
        synchronized (lock) {
            if (connection != null) {
                try {
                    connection.close();
                } catch (SQLException exception) {
                    logger.log(Level.WARNING, "Failed to close the database connection", exception);
                }
            }
        }
    }
}
