package com.quest.util;

import com.quest.objective.ObjectiveType;
import com.quest.quest.QuestObjectiveTemplate;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ValidationUtilTest {

    @Test
    void idsAreNormalizedAndValidated() {
        assertEquals("my_quest", ValidationUtil.id("My_Quest", "id"));
        assertThrows(IllegalArgumentException.class, () -> ValidationUtil.id("bad id!", "id"));
        assertThrows(IllegalArgumentException.class, () -> ValidationUtil.id("", "id"));
    }

    @Test
    void rangesRejectNegativeAndInvertedValues() {
        assertEquals(10, ValidationUtil.range(1, 10, "amount"));
        assertThrows(IllegalArgumentException.class, () -> ValidationUtil.range(10, 1, "amount"));
        assertThrows(IllegalArgumentException.class, () -> ValidationUtil.range(-1, 5, "amount"));
        assertThrows(IllegalArgumentException.class, () -> ValidationUtil.range(0, 5, "amount"));
    }

    @Test
    void rewardAmountsMustBeFiniteAndNonNegative() {
        assertEquals(0, ValidationUtil.nonNegative(0, "reward"));
        assertThrows(IllegalArgumentException.class, () -> ValidationUtil.nonNegative(-0.1, "reward"));
        assertThrows(IllegalArgumentException.class, () -> ValidationUtil.nonNegative(Double.NaN, "reward"));
        assertThrows(IllegalArgumentException.class, () -> ValidationUtil.nonNegative(Double.POSITIVE_INFINITY, "reward"));
    }

    @Test
    void objectiveTemplatesValidateTheirAmountsAndTargets() {
        assertThrows(IllegalArgumentException.class,
                () -> new QuestObjectiveTemplate(ObjectiveType.MINE_BLOCK, List.of(), 1, 1));
        assertDoesNotThrow(
                () -> new QuestObjectiveTemplate(ObjectiveType.CATCH_FISH, List.of(), 1, 2));
        assertThrows(IllegalArgumentException.class,
                () -> new QuestObjectiveTemplate(ObjectiveType.MINE_BLOCK, List.of("COAL_ORE"), 0, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new QuestObjectiveTemplate(ObjectiveType.MINE_BLOCK, List.of("COAL_ORE"), 5, 1));
    }
}
