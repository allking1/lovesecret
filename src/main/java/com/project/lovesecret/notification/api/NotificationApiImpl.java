package com.project.lovesecret.notification.api;

import com.project.lovesecret.notification.service.NotificationService;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** Forwards to {@link NotificationService}, where the transaction rules are declared. */
@Component
class NotificationApiImpl implements NotificationApi {

    private final NotificationService service;

    NotificationApiImpl(NotificationService service) {
        this.service = service;
    }

    @Override
    public void notify(long userId, NotificationType type, String content, Instant now) {
        service.notify(userId, type, content, now);
    }
}
