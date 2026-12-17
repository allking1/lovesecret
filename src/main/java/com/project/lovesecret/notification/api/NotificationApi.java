package com.project.lovesecret.notification.api;

import java.time.Instant;

/**
 * How other modules create notifications (SPEC 5.8). Reading them (list, unread count, mark as read) is the
 * module's own REST API, so it is not published here.
 */
public interface NotificationApi {

    /**
     * Creates a notification for {@code userId} with its final text (BR-NT-4: the text never depends on the
     * source data later). Runs inside the caller's transaction, so the notification commits or rolls back
     * together with what caused it (e.g. the {@code event_reminder} row).
     *
     * @param content the Vietnamese sentence shown to the user, at most 500 characters
     * @throws org.springframework.transaction.IllegalTransactionStateException outside a transaction
     */
    void notify(long userId, NotificationType type, String content, Instant now);
}
