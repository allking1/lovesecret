package com.project.lovesecret.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.project.lovesecret.breakup.service.BreakupService;
import com.project.lovesecret.common.mail.EmailMessage;
import com.project.lovesecret.common.mail.MailConfig;
import com.project.lovesecret.event.service.EventReminderJob;
import com.project.lovesecret.notification.api.NotificationApi;
import com.project.lovesecret.notification.api.NotificationType;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.RecordingEmailSender;
import com.project.lovesecret.support.RecordingEmailSender.Attempt;
import com.project.lovesecret.support.TestEvents;
import com.project.lovesecret.support.TestPairing;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Event reminders by e-mail (BR-EV-7, BR-NT-2, SPEC §7.4): sent to the owner only, after the reminder's transaction
 * commits, off the job's thread, once per reminder, never for other kinds, and a failed delivery never undoes the
 * reminder.
 *
 * <p>The event counts days from 12/08/2026, so day 100 is 19/11/2026 and 16/11 is its D-3.
 */
@IntegrationTest
class NotificationEmailTest {

    private static final LocalDate ORIGIN = LocalDate.of(2026, 8, 12);
    private static final LocalDate D_MINUS_3 = LocalDate.of(2026, 11, 16);
    private static final LocalTime REMINDER_TIME = LocalTime.of(8, 0);
    private static final String REMINDER = "Còn 3 ngày nữa là “Yêu nhau” tròn 100 ngày.";

    @Autowired
    EventReminderJob job;

    @Autowired
    NotificationApi notifications;

    @Autowired
    BreakupService breakups;

    @Autowired
    RecordingEmailSender mail;

    @Autowired
    @Qualifier(MailConfig.EXECUTOR)
    ThreadPoolTaskExecutor mailExecutor;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    long an;
    long binh;
    long coupleId;

    @BeforeEach
    void coupleOfAnAndBinh() {
        an = TestPairing.insertUser(jdbc, "An", clock.instant());
        binh = TestPairing.insertUser(jdbc, "Bình", clock.instant());
        coupleId = TestPairing.insertCouple(jdbc, an, binh, clock.instant());
        clock.set(LocalDateTime.of(D_MINUS_3, REMINDER_TIME));
    }

    @Test
    void BR_EV_7_reminderIsEmailedToTheOwnerOnly() {
        insertEventOfAn("Yêu nhau");

        assertThat(job.remindDue()).isEqualTo(1);

        List<EmailMessage> sent = mail.awaitSent(1);
        assertThat(sent).hasSize(1);
        EmailMessage email = sent.getFirst();
        assertThat(email.to()).isEqualTo(emailOf(an));
        assertThat(email.subject()).isEqualTo("Còn 3 ngày nữa là “Yêu nhau” tròn 100 ngày");
        assertThat(email.text())
                .isEqualTo("An ơi,\n\n" + REMINDER + "\n\nXem sự kiện: http://localhost:8080/event/events.html\n\n"
                        + "--\nThư nhắc từ LoveSecret\n");
        assertThat(email.html())
                .contains("An ơi,", REMINDER, "href=\"http://localhost:8080/event/events.html\"", "Xem sự kiện");
    }

    @Test
    void BR_EV_7_eventNameIsEscapedInTheHtml() {
        insertEventOfAn("<b>Anh</b> & em");

        assertThat(job.remindDue()).isEqualTo(1);

        EmailMessage email = mail.awaitSent(1).getFirst();
        assertThat(email.html()).contains("“&lt;b&gt;Anh&lt;/b&gt; &amp; em”").doesNotContain("<b>Anh");
        assertThat(email.text()).contains("“<b>Anh</b> & em”"); // plain text needs no escaping
    }

    @Test
    void BR_EV_9_jobRunTwice_oneEmail() {
        insertEventOfAn("Yêu nhau");

        assertThat(job.remindDue()).isEqualTo(1);
        assertThat(job.remindDue()).isZero();
        notifyMarker();

        assertThat(subjectsSent(2)).containsExactlyInAnyOrder("Còn 3 ngày nữa là “Yêu nhau” tròn 100 ngày", "marker");
    }

    @Test
    void BR_BR_2_pausedCouple_noEmail() {
        insertEventOfAn("Yêu nhau");
        breakups.pause(binh, clock.instant());

        assertThat(job.remindDue()).isZero();
        notifyMarker();

        assertThat(subjectsSent(1)).containsExactly("marker");
    }

    @Test
    void BR_NT_2_otherKindsAreNotEmailed() {
        transactions.executeWithoutResult(status -> Arrays.stream(NotificationType.values())
                .filter(type -> type != NotificationType.EVENT_REMINDER)
                .forEach(type -> notifications.notify(an, type, "Thông báo " + type + ".", clock.instant())));
        notifyMarker();

        assertThat(subjectsSent(1)).containsExactly("marker");
        assertThat(TestEvents.notificationCount(jdbc)).isEqualTo(NotificationType.values().length);
    }

    @Test
    void S7_4_rolledBackNotification_sendsNoEmail() {
        transactions.executeWithoutResult(status -> {
            notifications.notify(an, NotificationType.EVENT_REMINDER, REMINDER, clock.instant());
            status.setRollbackOnly();
        });
        notifyMarker();

        assertThat(subjectsSent(1)).containsExactly("marker");
    }

    /**
     * Sent after the commit, from the mail executor: the transaction stays open a moment after notifying, and no
     * e-mail leaves during that time; once it commits, the e-mail goes out from a mail thread and another connection
     * already sees the notification.
     */
    @Test
    void S7_4_emailIsSentAfterCommit_offTheCommittingThread() {
        AtomicReference<Integer> visibleWhileSending = new AtomicReference<>();
        mail.onSend(message -> visibleWhileSending.set(TestEvents.notificationCount(jdbc)));
        AtomicReference<Integer> attemptsBeforeCommit = new AtomicReference<>();

        transactions.executeWithoutResult(status -> {
            notifications.notify(an, NotificationType.EVENT_REMINDER, REMINDER, clock.instant());
            attemptsBeforeCommit.set(attemptsWithin(Duration.ofMillis(500)));
        });

        assertThat(attemptsBeforeCommit.get()).isZero();
        Attempt attempt = mail.awaitAttempts(1).getFirst();
        assertThat(visibleWhileSending.get()).isEqualTo(1);
        assertThat(attempt.threadName()).startsWith("mail-");
    }

    @Test
    void S7_4_failedDelivery_keepsTheReminderAndItsNotification() {
        insertEventOfAn("Yêu nhau");
        mail.failEverySend();

        assertThat(job.remindDue()).isEqualTo(1);

        assertThat(mail.awaitAttempts(1)).hasSize(1);
        assertThat(TestEvents.reminderCount(jdbc)).isEqualTo(1);
        assertThat(TestEvents.notificationCount(jdbc)).isEqualTo(1);
        assertThat(job.remindDue()).isZero(); // not retried: the reminder counts as done (BR-EV-9)
    }

    /** How many sends were attempted after waiting {@code window} (a send that should not happen gets that long). */
    private int attemptsWithin(Duration window) {
        await().pollDelay(window).atMost(window.plusSeconds(1)).until(() -> true);
        return mail.sent().size();
    }

    private void insertEventOfAn(String name) {
        TestEvents.insertEvent(jdbc, coupleId, an, name, ORIGIN, "DAY", clock.instant());
    }

    /**
     * An e-mailed notification committed after the step under test. Every e-mail the step could have caused was
     * handed to the mail executor at its own commit, before the marker's; so once the marker arrived and the
     * executor is idle, nothing else is on its way. Lets "no e-mail" be asserted without waiting for a timeout.
     */
    private void notifyMarker() {
        transactions.executeWithoutResult(
                status -> notifications.notify(binh, NotificationType.EVENT_REMINDER, "marker", clock.instant()));
    }

    private List<String> subjectsSent(int count) {
        mail.awaitSent(count);
        // Held for a moment: right after dequeuing a task, a worker is briefly counted as neither queued nor active.
        await().atMost(Duration.ofSeconds(10))
                .during(Duration.ofMillis(50))
                .until(() -> mailExecutor.getThreadPoolExecutor().getCompletedTaskCount()
                        == mailExecutor.getThreadPoolExecutor().getTaskCount());
        return mail.sent().stream().map(EmailMessage::subject).toList();
    }

    private String emailOf(long userId) {
        return jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, userId);
    }
}
