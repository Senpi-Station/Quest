package com.quest.generation;

import com.quest.objective.ObjectiveType;
import com.quest.quest.QuestCategory;
import com.quest.quest.QuestDifficulty;
import com.quest.quest.QuestInstance;
import com.quest.quest.QuestObjective;
import com.quest.quest.QuestObjectiveTemplate;
import com.quest.quest.QuestPeriod;
import com.quest.quest.QuestStatus;
import com.quest.quest.QuestTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Template based quest generator.
 *
 * <p>Selection is weighted-random with soft balancing: weights from the template,
 * difficulty and category are multiplied together and de-prioritized (never hard
 * excluded) when a difficulty or category has reached its quota. Recently played
 * templates are strongly de-prioritized. The same template is never assigned twice
 * in one cycle, and if the pool is too small fewer quests are generated instead of
 * duplicates.</p>
 *
 * <p>The random source is seeded from player UUID + cycle + period, so generation is
 * reproducible per player and cycle, and different for every player.</p>
 */
public final class QuestGenerator {

    private static final double RECENT_PENALTY = 0.15;
    private static final double DIFFICULTY_OVER_QUOTA_PENALTY = 0.1;

    private final Logger logger;

    public QuestGenerator(Logger logger) {
        this.logger = logger;
    }

    public List<QuestInstance> generate(UUID playerUuid, QuestPeriod period, String cycleId,
                                        Instant now, Instant expiresAt, List<QuestTemplate> templates,
                                        GenerationSettings settings, Set<String> recentTemplateIds) {
        return generate(playerUuid, period, cycleId, now, expiresAt, templates, settings,
                recentTemplateIds, Set.of(), settings.countFor(period));
    }

    /**
     * @param excludedTemplateIds templates already active this cycle - never assigned again
     * @param count               how many quests are missing (may be less than the configured count)
     */
    public List<QuestInstance> generate(UUID playerUuid, QuestPeriod period, String cycleId,
                                        Instant now, Instant expiresAt, List<QuestTemplate> templates,
                                        GenerationSettings settings, Set<String> recentTemplateIds,
                                        Set<String> excludedTemplateIds, int count) {
        if (count <= 0) {
            return List.of();
        }
        List<QuestTemplate> pool = templates.stream().filter(t -> t.supports(period)).toList();
        if (pool.isEmpty()) {
            logger.warning("No quest templates support period " + period + " - no quests generated.");
            return List.of();
        }

        SplittableRandom random = new SplittableRandom(seed(playerUuid, cycleId, period));
        Set<String> pickedIds = new HashSet<>(excludedTemplateIds == null ? Set.of() : excludedTemplateIds);
        Map<QuestCategory, Integer> categoryCounts = new EnumMap<>(QuestCategory.class);
        Map<QuestDifficulty, Integer> difficultyCounts = new EnumMap<>(QuestDifficulty.class);
        Map<QuestDifficulty, Integer> difficultyQuotas = difficultyQuotas(count, settings);
        Set<String> recent = recentTemplateIds == null ? Set.of() : recentTemplateIds;

        List<QuestInstance> generated = new ArrayList<>(count);
        for (int slot = 0; slot < count; slot++) {
            QuestTemplate template = pick(pool, pickedIds, categoryCounts, difficultyCounts,
                    difficultyQuotas, settings, recent, random);
            if (template == null) {
                logger.warning("Only " + generated.size() + " of " + count + " " + period
                        + " quests could be generated for " + playerUuid
                        + ": not enough distinct eligible templates.");
                break;
            }
            pickedIds.add(template.id());
            categoryCounts.merge(template.category(), 1, Integer::sum);
            difficultyCounts.merge(template.difficulty(), 1, Integer::sum);
            generated.add(instantiate(playerUuid, period, cycleId, now, expiresAt, template, settings, random));
        }
        return generated;
    }

    private QuestTemplate pick(List<QuestTemplate> pool, Set<String> pickedIds,
                               Map<QuestCategory, Integer> categoryCounts,
                               Map<QuestDifficulty, Integer> difficultyCounts,
                               Map<QuestDifficulty, Integer> difficultyQuotas,
                               GenerationSettings settings, Set<String> recent,
                               SplittableRandom random) {
        Map<QuestTemplate, Double> weights = new LinkedHashMap<>();
        double total = 0;
        List<QuestTemplate> candidates = pool.stream()
                .filter(template -> !pickedIds.contains(template.id()))
                .toList();
        if (candidates.isEmpty()) {
            return null;
        }
        // Hard category cap when enough other categories are available.
        if (settings.maxPerCategory() > 0) {
            List<QuestTemplate> underCap = candidates.stream()
                    .filter(template -> categoryCounts.getOrDefault(template.category(), 0)
                            < settings.maxPerCategory())
                    .toList();
            if (!underCap.isEmpty()) {
                candidates = underCap;
            }
        }
        for (QuestTemplate template : candidates) {
            double weight = template.weight()
                    * settings.difficultyWeight(template.difficulty())
                    * settings.categoryWeight(template.category());
            if (recent.contains(template.id())) {
                weight *= RECENT_PENALTY;
            }
            int quota = difficultyQuotas.getOrDefault(template.difficulty(), Integer.MAX_VALUE);
            if (difficultyCounts.getOrDefault(template.difficulty(), 0) >= quota) {
                weight *= DIFFICULTY_OVER_QUOTA_PENALTY;
            }
            if (weight <= 0) {
                weight = 0.001;
            }
            weights.put(template, weight);
            total += weight;
        }
        if (weights.isEmpty()) {
            return null;
        }
        double roll = random.nextDouble() * total;
        QuestTemplate last = null;
        for (Map.Entry<QuestTemplate, Double> entry : weights.entrySet()) {
            last = entry.getKey();
            roll -= entry.getValue();
            if (roll <= 0) {
                return entry.getKey();
            }
        }
        return last;
    }

    private QuestInstance instantiate(UUID playerUuid, QuestPeriod period, String cycleId,
                                      Instant now, Instant expiresAt, QuestTemplate template,
                                      GenerationSettings settings, SplittableRandom random) {
        List<QuestObjective> objectives = new ArrayList<>(template.objectives().size());
        for (QuestObjectiveTemplate objectiveTemplate : template.objectives()) {
            // Discovery objectives count each target once: expand groups into one
            // objective per target and never require more than a single discovery.
            if ((objectiveTemplate.type() == ObjectiveType.DISCOVER_BIOME
                    || objectiveTemplate.type() == ObjectiveType.VISIT_WORLD
                    || objectiveTemplate.type() == ObjectiveType.VISIT_LOCATION)
                    && objectiveTemplate.targets().size() > 1) {
                for (String target : objectiveTemplate.targets()) {
                    String name = switch (objectiveTemplate.type()) {
                        case DISCOVER_BIOME -> "Discover " + com.quest.util.TextUtil.humanize(target);
                        case VISIT_WORLD -> "Visit " + com.quest.util.TextUtil.humanize(target);
                        case VISIT_LOCATION -> "Visit " + QuestObjectiveTemplate.locationLabel(target);
                        default -> objectiveTemplate.describe();
                    };
                    objectives.add(new QuestObjective(UUID.randomUUID().toString(),
                            objectiveTemplate.type(), List.of(target), 1,
                            name, objectiveTemplate.world()));
                }
                continue;
            }
            int amount = objectiveTemplate.minAmount()
                    + random.nextInt(objectiveTemplate.maxAmount() - objectiveTemplate.minAmount() + 1);
            if (objectiveTemplate.type() == ObjectiveType.DISCOVER_BIOME
                    || objectiveTemplate.type() == ObjectiveType.VISIT_WORLD
                    || objectiveTemplate.type() == ObjectiveType.VISIT_LOCATION) {
                amount = 1;
            }
            objectives.add(new QuestObjective(
                    UUID.randomUUID().toString(),
                    objectiveTemplate.type(),
                    objectiveTemplate.targets(),
                    amount,
                    objectiveTemplate.describe(),
                    objectiveTemplate.world()));
        }
        double baseReward = template.minReward()
                + random.nextDouble() * (template.maxReward() - template.minReward());
        double reward = baseReward * template.difficulty().rewardMultiplier() * settings.rewardMultiplier();
        reward = Math.max(0, Math.round(reward * 100D) / 100D);

        return new QuestInstance(UUID.randomUUID(), playerUuid, template.id(), template.name(),
                template.category(), template.difficulty(), period, cycleId, reward,
                now, expiresAt, QuestStatus.ACTIVE, objectives, null, -1);
    }

    private Map<QuestDifficulty, Integer> difficultyQuotas(int count, GenerationSettings settings) {
        Map<QuestDifficulty, Integer> quotas = new EnumMap<>(QuestDifficulty.class);
        int totalWeight = 0;
        for (QuestDifficulty difficulty : QuestDifficulty.values()) {
            totalWeight += settings.difficultyWeight(difficulty);
        }
        if (totalWeight <= 0) {
            for (QuestDifficulty difficulty : QuestDifficulty.values()) {
                quotas.put(difficulty, count);
            }
            return quotas;
        }
        int assigned = 0;
        for (QuestDifficulty difficulty : QuestDifficulty.values()) {
            int quota = (int) Math.round((double) count * settings.difficultyWeight(difficulty) / totalWeight);
            quotas.put(difficulty, quota);
            assigned += quota;
        }
        // Trim or grow the quotas so they sum to the quest count.
        while (assigned > count) {
            QuestDifficulty largest = null;
            for (QuestDifficulty difficulty : QuestDifficulty.values()) {
                if (quotas.getOrDefault(difficulty, 0) > 0
                        && (largest == null || quotas.get(difficulty) > quotas.get(largest))) {
                    largest = difficulty;
                }
            }
            if (largest == null) {
                break;
            }
            quotas.merge(largest, -1, Integer::sum);
            assigned--;
        }
        while (assigned < count) {
            QuestDifficulty best = QuestDifficulty.EASY;
            for (QuestDifficulty difficulty : QuestDifficulty.values()) {
                if (settings.difficultyWeight(difficulty) > settings.difficultyWeight(best)) {
                    best = difficulty;
                }
            }
            quotas.merge(best, 1, Integer::sum);
            assigned++;
        }
        return quotas;
    }

    /** Stable, well-mixed seed for one player, cycle and period. */
    static long seed(UUID playerUuid, String cycleId, QuestPeriod period) {
        long seed = playerUuid.getMostSignificantBits() ^ Long.rotateLeft(playerUuid.getLeastSignificantBits(), 31);
        seed ^= cycleId.hashCode() * 0x9E3779B97F4A7C15L;
        seed ^= (period.ordinal() + 1L) * 0xC2B2AE3D27D4EB4FL;
        // Final avalanche (splitmix64 finalizer) so nearby inputs diverge.
        seed = (seed ^ (seed >>> 30)) * 0xBF58476D1CE4E5B9L;
        seed = (seed ^ (seed >>> 27)) * 0x94D049BB133111EBL;
        return seed ^ (seed >>> 31);
    }
}
