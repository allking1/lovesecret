package com.project.lovesecret.event.service;

import com.project.lovesecret.event.entity.EventCountType;
import java.time.format.DateTimeFormatter;

/**
 * The sentence of an event reminder (BR-EV-7), written once when the reminder is created (BR-NT-4). Short and
 * warm, naming the day rather than listing data. Draft wording; the developer reviews it with the UI.
 */
final class ReminderTexts {

    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("dd/MM");

    private ReminderTexts() {}

    /**
     * "Còn 3 ngày nữa là “Ngày yêu nhau” tròn 500 ngày." / "Ngày mai là “Sinh nhật em” (14/02)."
     *
     * @param name the event's name as stored (already normalized)
     */
    static String of(String name, EventCountType type, Milestones.Reminder reminder) {
        String when = reminder.daysBefore() == 1 ? "Ngày mai là " : "Còn " + reminder.daysBefore() + " ngày nữa là ";
        String event = "“" + name + "”";
        Milestones.Milestone milestone = reminder.milestone();
        return switch (type) {
            case DAY -> when + event + " tròn " + milestone.ordinal() + " ngày.";
            case MONTH -> when + event + " tròn " + milestone.ordinal() + " tháng.";
            case YEAR -> when + event + " tròn " + milestone.ordinal() + " năm.";
            case BIRTHDAY -> when + event + " (" + milestone.date().format(DAY_MONTH) + ").";
        };
    }
}
