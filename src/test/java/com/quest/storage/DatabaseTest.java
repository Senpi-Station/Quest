package com.quest.storage;

import com.quest.chains.QuestChainProgress;
import com.quest.economy.RewardTransaction;
import com.quest.economy.TransactionStatus;
import com.quest.objective.ObjectiveType;
import com.quest.quest.QuestCategory;
import com.quest.quest.QuestDifficulty;
import com.quest.quest.QuestInstance;
import com.quest.quest.QuestObjective;
import com.quest.quest.QuestPeriod;
import com.quest.quest.QuestStatus;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseTest {

    @TempDir
    Path tempDir;

    private DatabaseManager database;
    private PlayerRepository players;
    private QuestRepository quests;
    private RewardRepository rewards;
    private ChainRepository chains;
    private final UUID playerUuid = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

    @BeforeEach
    void setUp() throws Exception {
        openDatabase();
    }

    private void openDatabase() throws Exception {
        database = new DatabaseManager(tempDir.resolve("test.db"), Logger.getLogger("test"));
        database.open();
        players = new PlayerRepository(database);
        quests = new QuestRepository(database);
        rewards = new RewardRepository(database);
        chains = new ChainRepository(database);
    }

    @AfterEach
    void tearDown() {
        database.close();
    }

    private QuestInstance quest() {
        List<QuestObjective> objectives = List.of(
                new QuestObjective("o1", ObjectiveType.MINE_BLOCK, List.of("COAL_ORE"), 10, "Mine Coal"),
                new QuestObjective("o2", ObjectiveType.KILL_ENTITY, List.of("BLAZE"), 3,
                        "Kill Blaze", "world_nether"));
        return new QuestInstance(UUID.randomUUID(), playerUuid, "tpl", "Test Quest",
                QuestCategory.MINING, QuestDifficulty.NORMAL, QuestPeriod.DAILY, "D:2026-12-17",
                150.5, Instant.parse("2026-12-17T08:00:00Z"), Instant.parse("2026-12-18T00:00:00Z"),
                QuestStatus.ACTIVE, objectives, null, -1);
    }

    @Test
    void migrationReachesLatestVersionAndIsIdempotent() throws Exception {
        int version = database.supply(connection -> {
            try (var statement = connection.createStatement();
                 var result = statement.executeQuery("PRAGMA user_version")) {
                result.next();
                return result.getInt(1);
            }
        }).get(5, TimeUnit.SECONDS);
        assertEquals(DatabaseMigrator.LATEST_VERSION, version);

        database.close();
        openDatabase();
        assertTrue(players.find(playerUuid).get(5, TimeUnit.SECONDS).isEmpty());
    }

    @Test
    void playerRoundTrip() throws Exception {
        players.touch(playerUuid, "Steve", Instant.parse("2026-12-17T10:00:00Z")).get(5, TimeUnit.SECONDS);
        PlayerRepository.PlayerRow row = players.find(playerUuid).get(5, TimeUnit.SECONDS).orElseThrow();
        assertEquals("Steve", row.name());
        assertEquals(playerUuid, players.findUuidByName("steve").get(5, TimeUnit.SECONDS).orElseThrow());
        assertEquals(1, players.allUuids().get(5, TimeUnit.SECONDS).size());
    }

    @Test
    void questAndObjectivesRoundTrip() throws Exception {
        players.touch(playerUuid, "Steve", Instant.now()).get(5, TimeUnit.SECONDS);
        QuestInstance quest = quest();
        quests.saveNew(quest).get(5, TimeUnit.SECONDS);

        List<QuestInstance> loaded = quests.loadOpen(playerUuid).get(5, TimeUnit.SECONDS);
        assertEquals(1, loaded.size());
        QuestInstance first = loaded.get(0);
        assertEquals(quest.instanceId(), first.instanceId());
        assertEquals(2, first.objectives().size());
        assertEquals("WORLD_NETHER", first.objectives().get(1).world());
        assertEquals(QuestStatus.ACTIVE, first.status());

        first.objectives().get(0).addProgress(7);
        quests.saveProgress(first).get(5, TimeUnit.SECONDS);
        QuestInstance again = quests.find(quest.instanceId()).get(5, TimeUnit.SECONDS).orElseThrow();
        assertEquals(7, again.objectives().get(0).displayProgress());
    }

    @Test
    void dataSurvivesReopen() throws Exception {
        players.touch(playerUuid, "Steve", Instant.now()).get(5, TimeUnit.SECONDS);
        QuestInstance quest = quest();
        quests.saveNew(quest).get(5, TimeUnit.SECONDS);

        database.close();
        openDatabase();

        assertEquals(1, quests.loadOpen(playerUuid).get(5, TimeUnit.SECONDS).size());
    }

    @Test
    void rewardTransactionsAreUniquePerQuest() throws Exception {
        UUID questId = UUID.randomUUID();
        RewardTransaction first = RewardTransaction.pending(playerUuid, questId, 100, "USD", Instant.now());
        assertTrue(rewards.createIfAbsent(first).get(5, TimeUnit.SECONDS));
        RewardTransaction duplicate = RewardTransaction.pending(playerUuid, questId, 100, "USD", Instant.now());
        assertFalse(rewards.createIfAbsent(duplicate).get(5, TimeUnit.SECONDS));
        assertEquals(first.transactionId(),
                rewards.findByQuest(questId).get(5, TimeUnit.SECONDS).orElseThrow().transactionId());
    }

    @Test
    void startupFlagsOnlyProcessingTransactionsAsUncertain() throws Exception {
        Instant now = Instant.now();
        RewardTransaction processing = RewardTransaction.pending(playerUuid, UUID.randomUUID(), 100, "USD", now)
                .transition(TransactionStatus.PROCESSING, "attempt", now);
        rewards.createIfAbsent(processing).get(5, TimeUnit.SECONDS);
        rewards.update(processing).get(5, TimeUnit.SECONDS);
        RewardTransaction pending = RewardTransaction.pending(playerUuid, UUID.randomUUID(), 50, "USD", now);
        rewards.createIfAbsent(pending).get(5, TimeUnit.SECONDS);

        assertEquals(1, rewards.flagUncertainOnStartup(now).get(5, TimeUnit.SECONDS));
        assertEquals(TransactionStatus.NEEDS_RECONCILIATION,
                rewards.find(processing.transactionId()).get(5, TimeUnit.SECONDS).orElseThrow().status());
        assertEquals(TransactionStatus.PENDING,
                rewards.find(pending.transactionId()).get(5, TimeUnit.SECONDS).orElseThrow().status());
        assertEquals(1, rewards.pendingFor(playerUuid).get(5, TimeUnit.SECONDS).size());
    }

    @Test
    void chainProgressRoundTrip() throws Exception {
        Instant now = Instant.now();
        QuestChainProgress progress = QuestChainProgress.start(playerUuid, "miners_journey", now);
        chains.save(progress).get(5, TimeUnit.SECONDS);
        assertEquals(1, chains.loadAll(playerUuid).get(5, TimeUnit.SECONDS).size());

        chains.save(progress.advance(4, now.plusSeconds(60))).get(5, TimeUnit.SECONDS);
        QuestChainProgress loaded = chains.find(playerUuid, "miners_journey")
                .get(5, TimeUnit.SECONDS).orElseThrow();
        assertEquals(1, loaded.currentStage());
        assertEquals(QuestChainProgress.ChainStatus.IN_PROGRESS, loaded.status());
    }

    @Test
    void historyAndStatistics() throws Exception {
        players.touch(playerUuid, "Steve", Instant.now()).get(5, TimeUnit.SECONDS);
        QuestInstance quest = quest();
        quests.saveNew(quest).get(5, TimeUnit.SECONDS);
        quests.addHistory(quest, Instant.now(), "PAID").get(5, TimeUnit.SECONDS);

        QuestRepository.PlayerStats stats = quests.stats(playerUuid).get(5, TimeUnit.SECONDS);
        assertEquals(1, stats.completed());
        assertEquals(1, stats.dailyCompleted());
        assertEquals(0, stats.weeklyCompleted());
        assertEquals(150.5, stats.totalEarned(), 0.001);

        List<QuestRepository.HistoryEntry> history = quests.history(playerUuid, 0, 10).get(5, TimeUnit.SECONDS);
        assertEquals(1, history.size());
        assertEquals("PAID", history.get(0).rewardStatus());
        assertEquals(1, quests.historyCount(playerUuid).get(5, TimeUnit.SECONDS));
    }

    @Test
    void oldCyclesExpireAndRewardedQuestsStayCounted() throws Exception {
        players.touch(playerUuid, "Steve", Instant.now()).get(5, TimeUnit.SECONDS);
        QuestInstance quest = quest();
        quests.saveNew(quest).get(5, TimeUnit.SECONDS);
        quests.updateStatus(quest.instanceId(), QuestStatus.REWARDED).get(5, TimeUnit.SECONDS);

        assertEquals(1, quests.countOpen(playerUuid, QuestPeriod.DAILY, "D:2026-12-17").get(5, TimeUnit.SECONDS));
        assertEquals(1, quests.expireOtherCycles(playerUuid, QuestPeriod.DAILY, "D:2026-12-18").get(5, TimeUnit.SECONDS));
        assertEquals(0, quests.countOpen(playerUuid, QuestPeriod.DAILY, "D:2026-12-17").get(5, TimeUnit.SECONDS));
    }
}
