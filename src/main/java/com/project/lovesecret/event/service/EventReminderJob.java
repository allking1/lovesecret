package com.project.lovesecret.event.service;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.event.EventProperties;
import com.project.lovesecret.event.entity.Event;
import com.project.lovesecret.event.repository.EventRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;

/**
 * The daily event reminders (BR-EV-7, BR-EV-9), run at {@code event.reminder-time} in Asia/Ho_Chi_Minh by
 * {@link EventReminderScheduling}. Reminds only when today is exactly D-3 or D-1 of the next milestone; a day the
 * job did not run, or an event created after its D-3, is never caught up. Safe to run twice (SPEC §7.3): the
 * second run finds every reminder already recorded.
 *
 * <p>Reads events of ACTIVE couples in id batches, outside any transaction, and computes in memory which look
 * due; only those open a transaction ({@link EventReminderService}), which decides again under locks.
 */
@Service
public class EventReminderJob {

    private static final Logger log = LoggerFactory.getLogger(EventReminderJob.class);

    /** Rows read per query: bounds memory, not a business number. */
    static final int BATCH_SIZE = 200;

    private final EventRepository events;
    private final EventReminderService reminders;
    private final EventProperties properties;
    private final Clock clock;

    public EventReminderJob(
            EventRepository events, EventReminderService reminders, EventProperties properties, Clock clock) {
        this.events = events;
        this.reminders = reminders;
        this.properties = properties;
        this.clock = clock;
    }

    /** @return how many reminders this run created */
    public int remindDue() {
        Instant now = DatabaseTime.now(clock);
        LocalDate today = LocalDate.ofInstant(now, clock.getZone()); // BR-EV-6
        int sent = 0;
        long afterId = 0;
        List<Long> ids;
        do {
            ids = events.findIdsInActiveCouples(afterId, BATCH_SIZE);
            for (Event event : events.findAllById(ids)) {
                if (looksDue(event, today) && remind(event, today, now)) {
                    sent++;
                }
            }
            afterId = ids.isEmpty() ? afterId : ids.getLast();
        } while (ids.size() == BATCH_SIZE);
        if (sent > 0) {
            log.info("Sent {} event reminders", sent);
        }
        return sent;
    }

    private boolean looksDue(Event event, LocalDate today) {
        return Milestones.dueReminder(
                        event.getOriginDate(),
                        event.getCountType(),
                        today,
                        properties.reminderDaysBefore(),
                        properties.dayMilestoneStep())
                .isPresent();
    }

    /**
     * One reminder; an expected failure skips only that reminder and the run goes on, because the events after it
     * would otherwise lose today's reminder for good (nothing is caught up). Unexpected errors (bugs) still stop
     * the run and are logged by the scheduler.
     */
    private boolean remind(Event event, LocalDate today, Instant now) {
        try {
            return reminders.remindIfDue(event.getId(), event.getOwnerId(), today, now);
        } catch (BusinessException coupleChanged) {
            // PAUSED or ended since the scan: BR-BR-2, no reminder now and none caught up later.
            log.debug("Skipped reminder of eventId={}: {}", event.getId(), coupleChanged.errorCode());
            return false;
        } catch (DataIntegrityViolationException duplicate) {
            // The event lock makes this unreachable; the unique key is the last fence (BR-EV-9).
            log.warn("Reminder of eventId={} was already recorded", event.getId());
            return false;
        } catch (TransientDataAccessException transientFailure) {
            // Lock wait timeout, deadlock victim, lost connection…: this reminder is lost, the others are not.
            log.warn(
                    "Reminder of eventId={} failed: {}",
                    event.getId(),
                    transientFailure.getClass().getSimpleName());
            return false;
        }
    }
}
