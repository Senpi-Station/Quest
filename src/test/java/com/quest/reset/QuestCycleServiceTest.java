package com.quest.reset;

import com.quest.quest.QuestPeriod;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestCycleServiceTest {

    private final ZoneId utc = ZoneId.of("UTC");

    private QuestCycleService service(ZoneId zone, LocalTime daily, DayOfWeek weeklyDay, LocalTime weekly) {
        return new QuestCycleService(zone, daily, weeklyDay, weekly);
    }

    @Test
    void dailyCycleUsesMidnightBoundary() {
        QuestCycleService service = service(utc, LocalTime.MIDNIGHT, DayOfWeek.MONDAY, LocalTime.MIDNIGHT);
        QuestCycleService.Cycle cycle = service.daily(Instant.parse("2026-12-17T10:00:00Z"));
        assertEquals("D:2026-12-17", cycle.id());
        assertEquals(Instant.parse("2026-12-17T00:00:00Z"), cycle.start());
        assertEquals(Instant.parse("2026-12-18T00:00:00Z"), cycle.end());
        assertTrue(cycle.contains(Instant.parse("2026-12-17T23:59:59Z")));
    }

    @Test
    void exactResetInstantBelongsToTheNewCycle() {
        QuestCycleService service = service(utc, LocalTime.MIDNIGHT, DayOfWeek.MONDAY, LocalTime.MIDNIGHT);
        assertEquals("D:2026-12-17", service.daily(Instant.parse("2026-12-17T00:00:00Z")).id());
    }

    @Test
    void nonMidnightResetShiftsTheCycle() {
        QuestCycleService service = service(utc, LocalTime.of(4, 0), DayOfWeek.MONDAY, LocalTime.MIDNIGHT);
        assertEquals("D:2026-12-16", service.daily(Instant.parse("2026-12-17T03:30:00Z")).id());
        assertEquals("D:2026-12-17", service.daily(Instant.parse("2026-12-17T04:00:00Z")).id());
    }

    @Test
    void weeklyCycleStartsOnConfiguredDay() {
        QuestCycleService service = service(utc, LocalTime.MIDNIGHT, DayOfWeek.MONDAY, LocalTime.MIDNIGHT);
        assertEquals("W:2026-12-14", service.weekly(Instant.parse("2026-12-17T10:00:00Z")).id());
        assertEquals("W:2026-12-07", service.weekly(Instant.parse("2026-12-13T23:00:00Z")).id());
    }

    @Test
    void weeklyCycleHonoursResetTime() {
        QuestCycleService service = service(utc, LocalTime.MIDNIGHT, DayOfWeek.WEDNESDAY, LocalTime.of(12, 0));
        assertEquals("W:2026-12-09", service.weekly(Instant.parse("2026-12-16T11:00:00Z")).id());
        assertEquals("W:2026-12-16", service.weekly(Instant.parse("2026-12-16T12:00:00Z")).id());
    }

    @Test
    void dstDayIsTwentyThreeHoursInNewYork() {
        QuestCycleService service = service(ZoneId.of("America/New_York"),
                LocalTime.MIDNIGHT, DayOfWeek.MONDAY, LocalTime.MIDNIGHT);
        QuestCycleService.Cycle cycle = service.daily(Instant.parse("2026-03-08T15:00:00Z"));
        assertEquals("D:2026-03-08", cycle.id());
        assertEquals(Duration.ofHours(23), Duration.between(cycle.start(), cycle.end()));
    }

    @Test
    void remainingTimeNeverGoesNegative() {
        QuestCycleService service = service(utc, LocalTime.MIDNIGHT, DayOfWeek.MONDAY, LocalTime.MIDNIGHT);
        QuestCycleService.Cycle cycle = service.daily(Instant.parse("2026-12-17T10:00:00Z"));
        assertEquals(Duration.ofHours(14), cycle.remaining(Instant.parse("2026-12-17T10:00:00Z")));
        assertEquals(Duration.ZERO, cycle.remaining(Instant.parse("2026-12-19T10:00:00Z")));
    }

    @Test
    void chainPeriodHasNoCycle() {
        QuestCycleService service = service(utc, LocalTime.MIDNIGHT, DayOfWeek.MONDAY, LocalTime.MIDNIGHT);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> service.cycle(QuestPeriod.CHAIN, Instant.now()));
    }
}
