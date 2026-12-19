package com.project.lovesecret.notification.service;

import com.project.lovesecret.notification.api.NotificationType;

/**
 * A just-created notification that must also be e-mailed (BR-NT-2). Published inside the notification's
 * transaction, delivered to {@link NotificationEmailListener} after it commits. Carries no address: the listener
 * reads it when sending.
 *
 * @param content the notification's sentence, the same in the web app and in the e-mail
 */
public record NotificationEmailRequested(long notificationId, long userId, NotificationType type, String content) {

    /** Ids only: the content quotes an event name, user content that never goes to logs. */
    @Override
    public String toString() {
        return "NotificationEmailRequested[notificationId=" + notificationId + ", userId=" + userId + ", type=" + type
                + "]";
    }
}
