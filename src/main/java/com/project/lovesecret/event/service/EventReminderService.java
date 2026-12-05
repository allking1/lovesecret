package com.project.lovesecret.event.service;

import com.project.lovesecret.event.EventProperties;
import com.project.lovesecret.event.entity.Event;
import com.project.lovesecret.event.entity.EventReminder;
import com.project.lovesecret.event.repository.EventReminderRepository;
import com.project.lovesecret.event.repository.EventRepository;
import com.project.lovesecret.notification.api.NotificationApi;
import com.project.lovesecret.notification.api.NotificationType;
import com.project.lovesecret.pairing.api.CoupleApi;
import com.project.lovesecret.pairing.api.CoupleView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * One reminder, in one transaction of its own (BR-EV-7, BR-EV-9, DATA-MODEL §3.5), called by
 * {@link EventReminderJob} for each event that looked due. A separate bean, so each call really gets its own
 * transaction: one failing reminder rolls back only itself, never the rest of the run (which would be lost for
 * good, as nothing is caught up).
 *
 * <p>Lock order {@code couple} (shared) → {@code event} (exclusive) → {@code users} (shared, through the
 * foreign key of {@code notification}), the same order as every user write. Two runs of the job, or the job and
 * a user changing the event, queue on the event row; the second reads the reminder the first committed
 * (READ_COMMITTED) and sends nothing. {@code uk_event_reminder_event_milestone_days} is the last fence.
 */
@Service
public class EventReminderService {

    private final CoupleApi couples;
    private final EventRepository events;
    private final EventReminderRepository reminders;
    private final NotificationApi notifications;
    private final EventProperties properties;

    public EventReminderService(
            CoupleApi couples,
            EventRepository events,
            EventReminderRepository reminders,
            NotificationApi notifications,
            EventProperties properties) {
        this.couples = couples;
        this.events = events;
        this.reminders = reminders;
        this.notifications = notifications;
        this.properties = properties;
    }

    /**
     * Sends the reminder of {@code eventId} if one is due {@code today} and was not sent yet.
     *
     * @param ownerId the owner seen by the job's scan; the event itself is re-read under its lock
     * @return whether a reminder was created
     * @throws com.project.lovesecret.common.error.BusinessException {@code COUPLE_PAUSED} or
     *     {@code NOT_IN_COUPLE} when the couple stopped being ACTIVE since the scan (BR-BR-2: no reminder, and
     *     none later either)
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean remindIfDue(long eventId, long ownerId, LocalDate today, Instant now) {
        CoupleView couple = couples.lockForWrite(ownerId, now); // BR-BR-2: PAUSED pauses reminders
        Optional<Event> locked = events.findByIdForUpdate(eventId)
                .filter(e -> e.isOwnedBy(ownerId) && e.getCoupleId() == couple.coupleId());
        if (locked.isEmpty()) {
            return false; // deleted since the scan
        }
        Event event = locked.orElseThrow();
        // Recomputed from the row as it is now: the origin may just have changed.
        Optional<Milestones.Reminder> due = Milestones.dueReminder(
                event.getOriginDate(),
                event.getCountType(),
                today,
                properties.reminderDaysBefore(),
                properties.dayMilestoneStep());
        if (due.isEmpty()) {
            return false;
        }
        Milestones.Reminder reminder = due.orElseThrow();
        LocalDate milestoneDate = reminder.milestone().date();
        if (reminders.isRecorded(event.getId(), milestoneDate, reminder.daysBefore())) {
            return false; // BR-EV-9: once per (event, milestone, days before)
        }
        reminders.save(EventReminder.record(event.getId(), milestoneDate, reminder.daysBefore(), now));
        notifications.notify(
                ownerId,
                NotificationType.EVENT_REMINDER,
                ReminderTexts.of(event.getName(), event.getCountType(), reminder),
                now);
        return true;
    }
}
