package com.quest.chains;

import com.quest.objective.ObjectiveType;
import com.quest.quest.QuestObjectiveTemplate;
import com.quest.quest.QuestPeriod;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestChainTest {

    private QuestObjectiveTemplate objective() {
        return new QuestObjectiveTemplate(ObjectiveType.MINE_BLOCK, List.of("COAL_ORE"), 1, 4);
    }

    @Test
    void validChainExposesItsStages() {
        QuestChain chain = new QuestChain("miners", "Miners", "desc", "DIAMOND_PICKAXE", true,
                QuestPeriod.WEEKLY,
                List.of(new QuestChain.Stage("One", 100, List.of(objective())),
                        new QuestChain.Stage("Two", 200, List.of(objective()))));
        assertEquals(2, chain.stageCount());
        assertEquals("One", chain.stage(0).name());
        assertFalse(chain.isFinalStage(0));
        assertTrue(chain.isFinalStage(1));
    }

    @Test
    void chainsNeedAtLeastOneStage() {
        assertThrows(IllegalArgumentException.class, () -> new QuestChain("id", "n", "d", "PAPER",
                true, QuestPeriod.WEEKLY, List.of()));
    }

    @Test
    void chainResetPeriodMustBeDailyOrWeekly() {
        assertThrows(IllegalArgumentException.class, () -> new QuestChain("id", "n", "d", "PAPER",
                false, QuestPeriod.CHAIN, List.of(new QuestChain.Stage("s", 1, List.of(objective())))));
    }

    @Test
    void stagesNeedObjectivesAndANameAndNonNegativeReward() {
        assertThrows(IllegalArgumentException.class,
                () -> new QuestChain.Stage("s", 1, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new QuestChain.Stage(" ", 1, List.of(objective())));
        assertThrows(IllegalArgumentException.class,
                () -> new QuestChain.Stage("s", -1, List.of(objective())));
    }
}
