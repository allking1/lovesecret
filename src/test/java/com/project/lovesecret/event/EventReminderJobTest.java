package com.project.lovesecret.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.breakup.service.BreakupService;
import com.project.lovesecret.event.dto.UpdateEventRequest;
import com.project.lovesecret.event.service.EventReminderJob;
import com.project.lovesecret.event.service.EventService;
import com.project.lovesecret.support.Concurrently;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.LockWaits;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestEvents;
import com.project.lovesecret.support.TestPairing;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;

/**
 * The reminder job (BR-EV-7, BR-EV-9, SPEC §7.3): exactly on D-3 and D-1, once each, never caught up, paused with
 * the couple (BR-BR-2), following a changed origin, and safe when run twice, also at the same time.
 *
 * <p>The event counts days from 12/08/2026, so day 100 is 19/11/2026: D-3 is 16/11, D-1 is 18/11.
 */
@IntegrationTest
class EventReminderJobTest {

    private static final long SECONDS = 10;
    private static final LocalDate ORIGIN = LocalDate.of(2026, 8, 12);
    private static final LocalDate MILESTONE = LocalDate.of(2026, 11, 19);
    private static final LocalTime REMINDER_TIME = LocalTime.of(8, 0);

    @Autowired
    EventReminderJob job;

    @Autowired
    EventService events;

    @Autowired
    BreakupService breakups;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    MySQLContainer mysql;

    long an;
    long coupleId;
    long eventId;

    @BeforeEach
    void eventOfAn() {
        an = TestPairing.insertUser(jdbc, "An", clock.instant());
        long binh = TestPairing.insertUser(jdbc, "Bình", clock.instant());
        coupleId = TestPairing.insertCouple(jdbc, an, binh, clock.instant());
        eventId = TestEvents.insertEvent(jdbc, coupleId, an, "Yêu nhau", ORIGIN, "DAY", clock.instant());
    }

    @Test
    void BR_EV_7_BR_EV_9_remindsOnDMinus3AndDMinus1Only() {
        assertThat(runOn(MILESTONE.minusDays(4))).isZero();
        assertThat(runOn(MILESTONE.minusDays(3))).isEqualTo(1);
        assertThat(runOn(MILESTONE.minusDays(2))).isZero();
        assertThat(runOn(MILESTONE.minusDays(1))).isEqualTo(1);
        assertThat(runOn(MILESTONE)).isZero();

        assertThat(reminders()).containsExactly(MILESTONE + "/3", MILESTONE + "/1");
        List<Map<String, Object>> notifications =
                jdbc.queryForList("SELECT user_id, type, content, read_at FROM notification ORDER BY id");
        assertThat(notifications).hasSize(2);
        assertThat(notifications).allSatisfy(n -> {
            assertThat(((Number) n.get("user_id")).longValue()).isEqualTo(an);
            assertThat(n.get("type")).isEqualTo("EVENT_REMINDER");
            assertThat(n.get("read_at")).isNull();
        });
        assertThat(notifications.get(0).get("content")).isEqualTo("Còn 3 ngày nữa là “Yêu nhau” tròn 100 ngày.");
        assertThat(notifications.get(1).get("content")).isEqualTo("Ngày mai là “Yêu nhau” tròn 100 ngày.");
    }

    @Test
    void BR_EV_9_runTwice_remindsOnce() {
        assertThat(runOn(MILESTONE.minusDays(3))).isEqualTo(1);
        assertThat(job.remindDue()).isZero();

        assertThat(TestEvents.reminderCount(jdbc)).isEqualTo(1);
        assertThat(TestEvents.notificationCount(jdbc)).isEqualTo(1);
    }

    @RepeatedTest(5)
    void BR_EV_9_twoRunsAtOnce_remindOnce() throws Exception {
        clock.set(LocalDateTime.of(MILESTONE.minusDays(3), REMINDER_TIME));

        List<Integer> sent = Concurrently.repeat(2, job::remindDue);

        assertThat(sent).containsExactlyInAnyOrder(1, 0);
        assertThat(TestEvents.reminderCount(jdbc)).isEqualTo(1);
        assertThat(TestEvents.notificationCount(jdbc)).isEqualTo(1);
    }

    @Test
    void BR_EV_9_eventCreatedAfterDMinus3_noCatchUp() {
        jdbc.update("DELETE FROM event");
        clock.set(LocalDateTime.of(MILESTONE.minusDays(2), REMINDER_TIME));
        TestEvents.insertEvent(jdbc, coupleId, an, "Yêu nhau", ORIGIN, "DAY", clock.instant());

        assertThat(job.remindDue()).isZero();
        assertThat(runOn(MILESTONE.minusDays(1))).isEqualTo(1);

        assertThat(reminders()).containsExactly(MILESTONE + "/1");
    }

    @Test
    void BR_BR_2_pausedCouple_noReminder_notCaughtUpAfterRestore() {
        clock.set(LocalDateTime.of(MILESTONE.minusDays(3), REMINDER_TIME));
        breakups.pause(an, clock.instant());

        assertThat(job.remindDue()).isZero();
        restore();
        assertThat(runOn(MILESTONE.minusDays(2))).isZero();
        assertThat(runOn(MILESTONE.minusDays(1))).isEqualTo(1);

        assertThat(reminders()).containsExactly(MILESTONE + "/1");
    }

    @Test
    void BR_EV_9_originChanged_remindsForTheNewMilestone() {
        assertThat(runOn(MILESTONE.minusDays(3))).isEqualTo(1);

        // Two days later origin: day 100 moves to 21/11, so 18/11 is its D-3 (not D-1 of 19/11 any more).
        events.update(an, eventId, new UpdateEventRequest(null, ORIGIN.plusDays(2), null));
        assertThat(runOn(MILESTONE.minusDays(1))).isEqualTo(1);

        assertThat(reminders()).containsExactly(MILESTONE + "/3", MILESTONE.plusDays(2) + "/3");
    }

    @Test
    void BR_EV_2_deletedEvent_takesItsRemindersButNotTheNotification() {
        assertThat(runOn(MILESTONE.minusDays(3))).isEqualTo(1);

        events.delete(an, eventId);

        assertThat(TestEvents.reminderCount(jdbc)).isZero(); // ON DELETE CASCADE
        assertThat(TestEvents.notificationCount(jdbc)).isEqualTo(1); // BR-NT-4: kept, it is only text
    }

    /**
     * The job meets a user changing the event: it waits on the event row, then re-reads it and judges the new
     * origin (no reminder for the milestone the event no longer has).
     */
    @Test
    void BR_EV_9_jobWaitingOnOriginChange_judgesTheNewOrigin() throws Exception {
        clock.set(LocalDateTime.of(MILESTONE.minusDays(3), REMINDER_TIME));
        CountDownLatch changed = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> change = CompletableFuture.runAsync(() -> transactions.executeWithoutResult(s -> {
            events.update(an, eventId, new UpdateEventRequest(null, ORIGIN.plusDays(1), null)); // joins: lock held
            changed.countDown();
            await(release);
        }));
        assertThat(changed.await(SECONDS, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Integer> run = CompletableFuture.supplyAsync(job::remindDue);
        try {
            LockWaits.awaitWaiting(mysql, 1);
        } finally {
            release.countDown();
        }
        change.get(SECONDS, TimeUnit.SECONDS);

        assertThat(run.get(SECONDS, TimeUnit.SECONDS)).isZero();
        assertThat(TestEvents.reminderCount(jdbc)).isZero();
    }

    /** The job meets the owner deleting the event: it waits on the row, then finds nothing to remind. */
    @Test
    void BR_EV_9_jobWaitingOnDeletion_remindsNothing() throws Exception {
        clock.set(LocalDateTime.of(MILESTONE.minusDays(3), REMINDER_TIME));
        CountDownLatch deleted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> deletion = CompletableFuture.runAsync(() -> transactions.executeWithoutResult(s -> {
            events.delete(an, eventId); // joins: the row lock is held until release
            deleted.countDown();
            await(release);
        }));
        assertThat(deleted.await(SECONDS, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Integer> run = CompletableFuture.supplyAsync(job::remindDue);
        try {
            LockWaits.awaitWaiting(mysql, 1);
        } finally {
            release.countDown();
        }
        deletion.get(SECONDS, TimeUnit.SECONDS);

        assertThat(run.get(SECONDS, TimeUnit.SECONDS)).isZero();
        assertThat(TestEvents.reminderCount(jdbc)).isZero();
        assertThat(TestEvents.notificationCount(jdbc)).isZero();
    }

    /**
     * SPEC §7.3: a reminder that fails on a lock (here a deadlock victim; a lock wait timeout takes the same path) is
     * skipped without stopping the run, so the other due events are still reminded. Its transaction rolled back, so
     * nothing of it was recorded and a run later the same day sends it once.
     *
     * <p>The deadlock: a holder locks An's event and changes another row (so InnoDB, which rolls back the
     * transaction that changed fewer rows, picks the job as the victim); the job takes the couple row (shared) and
     * waits on the event; the holder then asks for the couple row exclusively. The holder rolls back at the end.
     */
    @RepeatedTest(3)
    void BR_EV_9_reminderLosingADeadlock_isSkipped_othersStillSent_rerunSendsIt() throws Exception {
        long secondEventId = TestEvents.insertEvent(jdbc, coupleId, an, "Gặp nhau", ORIGIN, "DAY", clock.instant());
        clock.set(LocalDateTime.of(MILESTONE.minusDays(3), REMINDER_TIME));
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch closeTheCycle = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> transactions.executeWithoutResult(s -> {
            jdbc.queryForList("SELECT id FROM event WHERE id = ? FOR UPDATE", eventId);
            jdbc.update("UPDATE event SET name = 'Đổi tạm' WHERE id = ?", secondEventId);
            locked.countDown();
            await(closeTheCycle);
            jdbc.queryForList("SELECT id FROM couple WHERE id = ? FOR UPDATE", coupleId);
            s.setRollbackOnly();
        }));
        assertThat(locked.await(SECONDS, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Integer> run = CompletableFuture.supplyAsync(job::remindDue);
        try {
            LockWaits.awaitWaiting(mysql, 1); // the job holds the couple row and waits on An's first event
        } finally {
            closeTheCycle.countDown();
        }
        holder.get(SECONDS, TimeUnit.SECONDS);

        assertThat(run.get(SECONDS, TimeUnit.SECONDS)).isEqualTo(1);
        assertThat(remindedEvents()).containsExactly(secondEventId);
        assertThat(TestEvents.notificationCount(jdbc)).isEqualTo(1);

        assertThat(job.remindDue()).isEqualTo(1);
        assertThat(remindedEvents()).containsExactlyInAnyOrder(secondEventId, eventId);
        assertThat(TestEvents.notificationCount(jdbc)).isEqualTo(2);
        assertThat(jdbc.queryForList("SELECT content FROM notification ORDER BY id", String.class))
                .containsExactly(
                        "Còn 3 ngày nữa là “Gặp nhau” tròn 100 ngày.", "Còn 3 ngày nữa là “Yêu nhau” tròn 100 ngày.");
    }

    private int runOn(LocalDate day) {
        clock.set(LocalDateTime.of(day, REMINDER_TIME));
        return job.remindDue();
    }

    private List<Long> remindedEvents() {
        return jdbc.queryForList("SELECT event_id FROM event_reminder ORDER BY id", Long.class);
    }

    private List<String> reminders() {
        return jdbc.queryForList(
                "SELECT CONCAT(milestone_date, '/', days_before) FROM event_reminder ORDER BY id", String.class);
    }

    private void restore() {
        breakups.restore(an, clock.instant());
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("holder was never released");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}
