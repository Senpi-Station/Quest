package com.quest.reset;

import com.quest.quest.QuestPeriod;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Computes daily and weekly quest cycles in the server's configured timezone.
 *
 * <p>Cycle ids are derived from the cycle's start date ("D:2026-12-17",
 * "W:2026-12-14") so they are stable across restarts and DST changes. Boundaries
 * are always resolved through {@link ZonedDateTime}, never fixed offsets.</p>
 */
public final class QuestCycleService {

    public record Cycle(QuestPeriod period, String id, Instant start, Instant end) {
        public Cycle {
            if (period == null || !period.isTimed()) {
                throw new IllegalArgumentException("cycle period must be DAILY or WEEKLY");
            }
            if (!start.isBefore(end)) {
                throw new IllegalArgumentException("cycle start must be before its end");
            }
        }

        public boolean contains(Instant instant) {
            return !instant.isBefore(start) && instant.isBefore(end);
        }

        public Duration remaining(Instant now) {
            return now.isBefore(end) ? Duration.between(now, end) : Duration.ZERO;
        }
    }

    private final ZoneId zone;
    private final LocalTime dailyReset;
    private final DayOfWeek weeklyDay;
    private final LocalTime weeklyReset;

    public QuestCycleService(ZoneId zone, LocalTime dailyReset, DayOfWeek weeklyDay, LocalTime weeklyReset) {
        this.zone = zone;
        this.dailyReset = dailyReset;
        this.weeklyDay = weeklyDay;
        this.weeklyReset = weeklyReset;
    }

    public ZoneId zone() {
        return zone;
    }

    public Cycle daily(Instant now) {
        ZonedDateTime local = now.atZone(zone);
        LocalDate date = local.toLocalDate();
        if (local.toLocalTime().isBefore(dailyReset)) {
            date = date.minusDays(1);
        }
        Instant start = date.atTime(dailyReset).atZone(zone).toInstant();
        Instant end = date.plusDays(1).atTime(dailyReset).atZone(zone).toInstant();
        return new Cycle(QuestPeriod.DAILY, "D:" + date, start, end);
    }

    public Cycle weekly(Instant now) {
        ZonedDateTime local = now.atZone(zone);
        LocalDate today = local.toLocalDate();
        int daysBack = Math.floorMod(today.getDayOfWeek().getValue() - weeklyDay.getValue(), 7);
        LocalDate date = today.minusDays(daysBack);
        Instant candidate = date.atTime(weeklyReset).atZone(zone).toInstant();
        if (candidate.isAfter(now)) {
            date = date.minusWeeks(1);
        }
        Instant start = date.atTime(weeklyReset).atZone(zone).toInstant();
        Instant end = date.plusWeeks(1).atTime(weeklyReset).atZone(zone).toInstant();
        return new Cycle(QuestPeriod.WEEKLY, "W:" + date, start, end);
    }

    public Cycle cycle(QuestPeriod period, Instant now) {
        return switch (period) {
            case DAILY -> daily(now);
            case WEEKLY -> weekly(now);
            case CHAIN -> throw new IllegalArgumentException("chains have no timed cycle");
        };
    }
}
