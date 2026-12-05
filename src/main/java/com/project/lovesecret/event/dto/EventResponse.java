package com.project.lovesecret.event.dto;

import com.project.lovesecret.event.entity.EventCountType;
import java.time.LocalDate;

/**
 * One of the caller's events, with everything computed by the server for today in Asia/Ho_Chi_Minh
 * (BR-EV-6, BR-EV-10): the page only formats it.
 *
 * @param elapsed the number on the stamp
 * @param nextMilestone the first milestone on or after today (BR-EV-8)
 */
public record EventResponse(
        long id,
        String name,
        LocalDate originDate,
        EventCountType countType,
        Elapsed elapsed,
        NextMilestone nextMilestone) {

    /** BR-EV-10: day N, whole months/years, or days since the last birthday. */
    public record Elapsed(long value, ElapsedUnit unit) {}

    /**
     * @param ordinal the count reached that day in the event's unit (500 days, 22 months, 2 years, the age turned)
     * @param daysUntil 0 when the milestone is today ("Hôm nay")
     */
    public record NextMilestone(LocalDate date, long ordinal, long daysUntil) {}
}
