package com.project.lovesecret.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.project.lovesecret.notification.api.NotificationApi;
import com.project.lovesecret.notification.api.NotificationType;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestEvents;
import com.project.lovesecret.support.TestPairing;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creating notifications (SPEC 5.8, written early in slice 6): only inside the caller's transaction, so a
 * notification commits or rolls back with what caused it (BR-NT-4, SPEC §7.3).
 */
@IntegrationTest
class NotificationApiTest {

    @Autowired
    NotificationApi notifications;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Test
    void notify_outsideTransaction_refused() {
        long an = TestPairing.insertUser(jdbc, "An", clock.instant());

        assertThatThrownBy(() -> notifications.notify(an, NotificationType.EVENT_REMINDER, "Chào", clock.instant()))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(TestEvents.notificationCount(jdbc)).isZero();
    }

    @Test
    void BR_NT_4_rolledBackWithTheCaller() {
        long an = TestPairing.insertUser(jdbc, "An", clock.instant());

        transactions.executeWithoutResult(status -> {
            notifications.notify(an, NotificationType.EVENT_REMINDER, "Chào", clock.instant());
            status.setRollbackOnly();
        });
        assertThat(TestEvents.notificationCount(jdbc)).isZero();

        transactions.executeWithoutResult(
                status -> notifications.notify(an, NotificationType.EVENT_REMINDER, "Chào", clock.instant()));
        assertThat(jdbc.queryForObject("SELECT content FROM notification", String.class))
                .isEqualTo("Chào");
    }
}
