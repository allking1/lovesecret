package com.project.lovesecret.event.service;

import com.project.lovesecret.event.dto.ElapsedUnit;
import com.project.lovesecret.event.entity.EventCountType;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * The date arithmetic of events (SPEC BR-EV-3…5, BR-EV-8…10), as pure functions of the origin, the way of
 * counting and today (Asia/Ho_Chi_Minh, BR-EV-6). No Spring, no clock: the callers pass "today", so every rule
 * is tested on its own (SPEC 5.2 test table).
 *
 * <p>Milestones are always computed from the origin (BR-EV-4), never by adding to the previous one, and never by
 * looping from the origin: an estimate from {@code ChronoUnit.between} is corrected by at most one step, so an
 * origin in 1900 costs the same as one last week.
 *
 * <p>An origin after today never comes from the API (BR-EV-8); if one ever meets a "today" before it (the clock
 * was set back), nothing has elapsed yet: counting starts from the origin, and the days until the first
 * milestone are still counted from the real today.
 */
public final class Milestones {

    private Milestones() {}

    /**
     * The first milestone on or after today (BR-EV-8).
     *
     * @param ordinal the count reached on that day, in the event's own unit: 500 (days), 22 (months), 2 (years),
     *     or the age turned on a birthday
     * @param daysUntil 0 when the milestone is today
     */
    public record Milestone(LocalDate date, long ordinal, long daysUntil) {}

    /** The number on the event's stamp (BR-EV-10). */
    public record Elapsed(long value, ElapsedUnit unit) {}

    /** A reminder due today: {@code daysBefore} days before {@code milestone} (BR-EV-7, BR-EV-9). */
    public record Reminder(Milestone milestone, int daysBefore) {}

    /**
     * BR-EV-3/4/5/8: the first milestone {@code >= today}. {@code DAY}: milestone k is day {@code k·step}, i.e.
     * {@code origin + k·step − 1}. Otherwise: milestone n ({@code n >= 1}) is {@code origin.plusMonths(n)} or
     * {@code origin.plusYears(n)}, which already lands on the last day of a shorter month (BR-EV-5).
     */
    public static Milestone next(LocalDate origin, EventCountType type, LocalDate today, int dayStep) {
        LocalDate from = startOfCounting(origin, today);
        if (type == EventCountType.DAY) {
            long day = dayNumber(origin, from);
            long ordinal = ceilDiv(day, dayStep) * dayStep;
            LocalDate date = origin.plusDays(ordinal - 1);
            return new Milestone(date, ordinal, ChronoUnit.DAYS.between(today, date));
        }
        ChronoUnit unit = periodOf(type);
        long reached = reached(origin, unit, from);
        long ordinal = reached >= 1 && plus(origin, unit, reached).equals(from) ? reached : reached + 1;
        LocalDate date = plus(origin, unit, ordinal);
        return new Milestone(date, ordinal, ChronoUnit.DAYS.between(today, date));
    }

    /**
     * BR-EV-10: {@code DAY} shows day N (BR-EV-3); {@code MONTH}/{@code YEAR} the whole months/years reached,
     * judged by the milestones themselves (31/01 → 28/02 is one month, BR-EV-5), or day N before the first one;
     * {@code BIRTHDAY} the days since the last birthday, 0 on the birthday itself.
     */
    public static Elapsed elapsed(LocalDate origin, EventCountType type, LocalDate today) {
        LocalDate from = startOfCounting(origin, today);
        long day = dayNumber(origin, from);
        return switch (type) {
            case DAY -> new Elapsed(day, ElapsedUnit.DAY);
            case MONTH -> wholeUnitsOrDays(reached(origin, ChronoUnit.MONTHS, from), ElapsedUnit.MONTH, day);
            case YEAR -> wholeUnitsOrDays(reached(origin, ChronoUnit.YEARS, from), ElapsedUnit.YEAR, day);
            case BIRTHDAY -> {
                LocalDate lastBirthday = origin.plusYears(reached(origin, ChronoUnit.YEARS, from));
                yield new Elapsed(ChronoUnit.DAYS.between(lastBirthday, from), ElapsedUnit.DAY);
            }
        };
    }

    /**
     * BR-EV-9: a reminder only when today is exactly one of {@code daysBefore} days before the next milestone.
     * Nothing for a day that was missed (no catching up), nothing on the milestone itself.
     */
    public static Optional<Reminder> dueReminder(
            LocalDate origin, EventCountType type, LocalDate today, List<Integer> daysBefore, int dayStep) {
        Milestone next = next(origin, type, today, dayStep);
        return daysBefore.stream()
                .filter(days -> days == next.daysUntil())
                .findFirst()
                .map(days -> new Reminder(next, days));
    }

    /** BR-EV-3: the origin is day 1. */
    private static long dayNumber(LocalDate origin, LocalDate day) {
        return ChronoUnit.DAYS.between(origin, day) + 1;
    }

    /**
     * The largest n ({@code >= 0}) with {@code plus(origin, n) <= day}. {@code between} never overshoots, but
     * undercounts by one when the milestone was moved to a shorter month's last day (31/01 + 1 month = 28/02:
     * {@code between(31/01, 28/02)} is 0). One correction step is enough: the milestone after that one falls in
     * a later month.
     */
    private static long reached(LocalDate origin, ChronoUnit unit, LocalDate day) {
        long n = unit.between(origin, day);
        return plus(origin, unit, n + 1).isAfter(day) ? n : n + 1;
    }

    private static Elapsed wholeUnitsOrDays(long reached, ElapsedUnit unit, long day) {
        return reached >= 1 ? new Elapsed(reached, unit) : new Elapsed(day, ElapsedUnit.DAY);
    }

    private static LocalDate plus(LocalDate origin, ChronoUnit unit, long n) {
        return origin.plus(n, unit);
    }

    private static ChronoUnit periodOf(EventCountType type) {
        return switch (type) {
            case MONTH -> ChronoUnit.MONTHS;
            case YEAR, BIRTHDAY -> ChronoUnit.YEARS;
            case DAY -> throw new IllegalArgumentException("DAY has no calendar period");
        };
    }

    private static LocalDate startOfCounting(LocalDate origin, LocalDate today) {
        return today.isBefore(origin) ? origin : today;
    }

    private static long ceilDiv(long value, long divisor) {
        return Math.ceilDiv(value, divisor);
    }
}
