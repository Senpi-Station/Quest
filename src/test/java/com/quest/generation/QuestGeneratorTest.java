package com.quest.generation;

import com.quest.objective.ObjectiveType;
import com.quest.quest.QuestCategory;
import com.quest.quest.QuestDifficulty;
import com.quest.quest.QuestInstance;
import com.quest.quest.QuestObjective;
import com.quest.quest.QuestObjectiveTemplate;
import com.quest.quest.QuestPeriod;
import com.quest.quest.QuestTemplate;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestGeneratorTest {

    private final QuestGenerator generator = new QuestGenerator(Logger.getLogger("test"));
    private final UUID player = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private final Instant now = Instant.parse("2026-12-17T10:00:00Z");
    private final Instant expires = Instant.parse("2026-12-18T00:00:00Z");

    private QuestTemplate template(String id, QuestCategory category, QuestDifficulty difficulty) {
        return new QuestTemplate(id, id, category, difficulty, 10,
                Set.of(QuestPeriod.DAILY, QuestPeriod.WEEKLY), 100, 200,
                List.of(new QuestObjectiveTemplate(ObjectiveType.MINE_BLOCK, List.of("COAL_ORE"), 1, 3)));
    }

    private List<QuestTemplate> manyTemplates(int count) {
        List<QuestTemplate> templates = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            templates.add(template("t" + i, QuestCategory.values()[i % QuestCategory.values().length],
                    QuestDifficulty.values()[i % QuestDifficulty.values().length]));
        }
        return templates;
    }

    @Test
    void generatesConfiguredCountsWithoutDuplicates() {
        List<QuestInstance> daily = generator.generate(player, QuestPeriod.DAILY, "D:2026-12-17",
                now, expires, manyTemplates(12), GenerationSettings.defaults(), Set.of());
        assertEquals(7, daily.size());
        assertEquals(7, daily.stream().map(QuestInstance::templateId).distinct().count());

        List<QuestInstance> weekly = generator.generate(player, QuestPeriod.WEEKLY, "W:2026-12-14",
                now, expires, manyTemplates(12), GenerationSettings.defaults(), Set.of());
        assertEquals(5, weekly.size());
        assertEquals(5, weekly.stream().map(QuestInstance::templateId).distinct().count());
    }

    @Test
    void generationIsDeterministicPerPlayerAndCycle() {
        List<QuestTemplate> templates = manyTemplates(12);
        List<String> first = generator.generate(player, QuestPeriod.DAILY, "D:2026-12-17",
                        now, expires, templates, GenerationSettings.defaults(), Set.of())
                .stream().map(QuestInstance::templateId).toList();
        List<String> second = generator.generate(player, QuestPeriod.DAILY, "D:2026-12-17",
                        now, expires, templates, GenerationSettings.defaults(), Set.of())
                .stream().map(QuestInstance::templateId).toList();
        assertEquals(first, second);

        UUID other = UUID.fromString("99999999-2222-3333-4444-555555555555");
        assertNotEquals(QuestGenerator.seed(player, "D:2026-12-17", QuestPeriod.DAILY),
                QuestGenerator.seed(other, "D:2026-12-17", QuestPeriod.DAILY));
    }

    @Test
    void excludedTemplatesAreNeverAssigned() {
        List<QuestTemplate> templates = manyTemplates(12);
        Set<String> excluded = new HashSet<>();
        for (int i = 0; i < 5; i++) {
            excluded.add(templates.get(i).id());
        }
        List<QuestInstance> generated = generator.generate(player, QuestPeriod.DAILY, "D:2026-12-17",
                now, expires, templates, GenerationSettings.defaults(), Set.of(), excluded, 7);
        assertEquals(7, generated.size());
        assertTrue(generated.stream().noneMatch(quest -> excluded.contains(quest.templateId())));
    }

    @Test
    void tooFewTemplatesGeneratesFewerQuestsInsteadOfDuplicates() {
        List<QuestInstance> generated = generator.generate(player, QuestPeriod.DAILY, "D:2026-12-17",
                now, expires, manyTemplates(3), GenerationSettings.defaults(), Set.of());
        assertEquals(3, generated.size());
        assertEquals(3, generated.stream().map(QuestInstance::templateId).distinct().count());
    }

    @Test
    void objectiveAmountsAndRewardsStayInTemplateRanges() {
        List<QuestInstance> generated = generator.generate(player, QuestPeriod.DAILY, "D:2026-12-17",
                now, expires, manyTemplates(12), GenerationSettings.defaults(), Set.of());
        for (QuestInstance quest : generated) {
            for (QuestObjective objective : quest.objectives()) {
                assertTrue(objective.requiredAmount() >= 1 && objective.requiredAmount() <= 3);
            }
            // EASY..EPIC multipliers are >= 1, base range is 100..200.
            assertTrue(quest.reward() >= 100 && quest.reward() <= 200 * QuestDifficulty.EPIC.rewardMultiplier());
        }
    }

    @Test
    void biomeObjectivesExpandToOnePerTarget() {
        QuestTemplate template = new QuestTemplate("biomes", "Biomes", QuestCategory.EXPLORATION,
                QuestDifficulty.NORMAL, 10, Set.of(QuestPeriod.DAILY), 100, 100,
                List.of(new QuestObjectiveTemplate(ObjectiveType.DISCOVER_BIOME,
                        List.of("PLAINS", "DESERT"), 1, 1)));
        List<QuestInstance> generated = generator.generate(player, QuestPeriod.DAILY, "D:2026-12-17",
                now, expires, List.of(template), GenerationSettings.defaults(), Set.of());
        assertEquals(1, generated.size());
        List<QuestObjective> objectives = generated.get(0).objectives();
        assertEquals(2, objectives.size());
        assertTrue(objectives.stream().allMatch(objective ->
                objective.targets().size() == 1 && objective.requiredAmount() == 1));
    }

    @Test
    void categoryCapIsRespectedWhenPossible() {
        List<QuestTemplate> templates = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            templates.add(template("t" + i, QuestCategory.values()[i % QuestCategory.values().length],
                    QuestDifficulty.NORMAL));
        }
        GenerationSettings settings = new GenerationSettings(7, 5,
                GenerationSettings.defaults().difficultyWeights(),
                GenerationSettings.defaults().categoryWeights(), 1, 1.0);
        List<QuestInstance> generated = generator.generate(player, QuestPeriod.DAILY, "D:2026-12-17",
                now, expires, templates, settings, Set.of());
        assertEquals(7, generated.size());
        java.util.Map<QuestCategory, Long> counts = generated.stream()
                .collect(java.util.stream.Collectors.groupingBy(QuestInstance::category,
                        java.util.stream.Collectors.counting()));
        assertTrue(counts.values().stream().allMatch(count -> count <= 1));
    }

    @Test
    void generationSettingsRejectNegativeCounts() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new GenerationSettings(-1, 5, java.util.Map.of(), java.util.Map.of(), 0, 1.0));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new GenerationSettings(7, 5, java.util.Map.of(), java.util.Map.of(), 0, Double.NaN));
    }

    @Test
    void multipleObjectivesAreKept() {
        QuestTemplate template = new QuestTemplate("multi", "Multi", QuestCategory.FARMING,
                QuestDifficulty.NORMAL, 10, Set.of(QuestPeriod.DAILY), 100, 100,
                List.of(
                        new QuestObjectiveTemplate(ObjectiveType.HARVEST_CROP, List.of("WHEAT"), 2, 2),
                        new QuestObjectiveTemplate(ObjectiveType.BREED_ANIMAL, List.of("COW"), 1, 1)));
        QuestInstance quest = generator.generate(player, QuestPeriod.DAILY, "D:2026-12-17",
                now, expires, List.of(template), GenerationSettings.defaults(), Set.of()).get(0);
        assertEquals(2, quest.objectives().size());
    }
}
