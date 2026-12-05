package com.project.lovesecret.notification.service;

import com.project.lovesecret.notification.api.NotificationType;
import com.project.lovesecret.notification.entity.Notification;
import com.project.lovesecret.notification.repository.NotificationRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates notifications (SPEC 5.8). Published through {@code notification.api.NotificationApi}.
 *
 * <p>{@link Propagation#MANDATORY}: a notification is always the consequence of another change (a reminder
 * recorded, a request accepted…), so it must commit or roll back with that change. Created in a transaction of
 * its own, a notification could remain for a change that was rolled back, or a job run again could create a
 * second one (SPEC §7.3).
 */
@Service
public class NotificationService {

    private final NotificationRepository notifications;

    public NotificationService(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void notify(long userId, NotificationType type, String content, Instant now) {
        notifications.save(Notification.create(userId, type, content, now));
    }
}
