package com.quest.quest;

import com.quest.objective.ObjectiveType;
import com.quest.quest.QuestObjectiveTemplate;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestInstanceTest {

    private QuestInstance quest() {
        List<QuestObjective> objectives = List.of(
                new QuestObjective("o1", ObjectiveType.MINE_BLOCK, List.of("COAL_ORE"), 10, "Mine Coal"),
                new QuestObjective("o2", ObjectiveType.KILL_ENTITY, List.of("ZOMBIE"), 5, "Kill Zombies"));
        return new QuestInstance(UUID.randomUUID(), UUID.randomUUID(), "tpl", "Test Quest",
                QuestCategory.MINING, QuestDifficulty.EASY, QuestPeriod.DAILY, "D:2026-12-17",
                100, Instant.now(), Instant.now().plusSeconds(3600), QuestStatus.ACTIVE, objectives, null, -1);
    }

    @Test
    void progressOnlyAppliesToMatchingObjectives() {
        QuestInstance quest = quest();
        quest.addProgress(ObjectiveType.MINE_BLOCK, "COAL_ORE", 4);
        quest.addProgress(ObjectiveType.MINE_BLOCK, "IRON_ORE", 4);
        quest.addProgress(ObjectiveType.KILL_ENTITY, "ZOMBIE", 2);
        assertEquals(4, quest.objectives().get(0).displayProgress());
        assertEquals(2, quest.objectives().get(1).displayProgress());
    }

    @Test
    void progressIsClampedAtRequiredAmount() {
        QuestInstance quest = quest();
        quest.addProgress(ObjectiveType.MINE_BLOCK, "COAL_ORE", 100);
        assertEquals(10, quest.objectives().get(0).displayProgress());
        assertTrue(quest.objectives().get(0).isCompleted());
        assertEquals(0, quest.addProgress(ObjectiveType.MINE_BLOCK, "COAL_ORE", 5));
    }

    @Test
    void completesOnlyWhenEveryObjectiveIsDone() {
        QuestInstance quest = quest();
        assertFalse(quest.isComplete());
        quest.addProgress(ObjectiveType.MINE_BLOCK, "COAL_ORE", 10);
        assertFalse(quest.isComplete());
        assertFalse(quest.refreshCompletion());
        quest.addProgress(ObjectiveType.KILL_ENTITY, "ZOMBIE", 5);
        assertTrue(quest.isComplete());
        assertTrue(quest.refreshCompletion());
        assertEquals(QuestStatus.COMPLETED, quest.status());
        assertFalse(quest.refreshCompletion(), "completion must only fire once");
    }

    @Test
    void locationObjectivesDescribeTheirCoordinates() {
        QuestObjectiveTemplate template = new QuestObjectiveTemplate(ObjectiveType.VISIT_LOCATION,
                List.of("WORLD,0,64,0,32"), 1, 1);
        assertEquals("Visit World (0, 64, 0)", template.describe());
    }

    @Test
    void worldConditionsAreEnforced() {
        QuestObjective objective = new QuestObjective("o", ObjectiveType.KILL_ENTITY,
                List.of("BLAZE"), 3, "Kill Blaze", "world_nether");
        assertTrue(objective.matches(ObjectiveType.KILL_ENTITY, "BLAZE", "WORLD_NETHER"));
        assertFalse(objective.matches(ObjectiveType.KILL_ENTITY, "BLAZE", "WORLD"));
        assertFalse(objective.matches(ObjectiveType.KILL_ENTITY, "BLAZE", null));
    }

    @Test
    void groupAliasesMatchThroughTargetSets() {
        QuestObjective objective = new QuestObjective("o", ObjectiveType.KILL_ENTITY,
                List.of("MONSTER"), 3, "Kill monsters");
        assertTrue(objective.matches(ObjectiveType.KILL_ENTITY, "MONSTER", "WORLD"));
        assertFalse(objective.matches(ObjectiveType.KILL_ENTITY, "ZOMBIE", "WORLD"));
    }

    @Test
    void snapshotIsIndependentOfLaterProgress() {
        QuestInstance quest = quest();
        quest.addProgress(ObjectiveType.MINE_BLOCK, "COAL_ORE", 3);
        QuestInstance snapshot = quest.snapshot();
        quest.addProgress(ObjectiveType.MINE_BLOCK, "COAL_ORE", 5);
        assertEquals(3, snapshot.objectives().get(0).displayProgress());
        assertEquals(8, quest.objectives().get(0).displayProgress());
        assertEquals(QuestStatus.ACTIVE, snapshot.status());
    }
}
