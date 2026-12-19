package com.project.lovesecret.notification.service;

import com.project.lovesecret.common.config.LimitsProperties;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.common.web.Cursor;
import com.project.lovesecret.common.web.PageResponse;
import com.project.lovesecret.notification.NotificationProperties;
import com.project.lovesecret.notification.api.NotificationType;
import com.project.lovesecret.notification.dto.NotificationResponse;
import com.project.lovesecret.notification.dto.ReadAllResponse;
import com.project.lovesecret.notification.dto.UnreadCountResponse;
import com.project.lovesecret.notification.entity.Notification;
import com.project.lovesecret.notification.repository.NotificationRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Notifications (SPEC 5.8). Creating them is published through {@code notification.api.NotificationApi}; reading
 * and marking as read serve this module's controller only. None of it needs a couple: notifications belong to the
 * person (BR-NT-4) and people without a couple receive pair requests.
 */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final LimitsProperties limits;
    private final NotificationProperties properties;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public NotificationService(
            NotificationRepository notifications,
            LimitsProperties limits,
            NotificationProperties properties,
            ApplicationEventPublisher events,
            Clock clock) {
        this.notifications = notifications;
        this.limits = limits;
        this.properties = properties;
        this.events = events;
        this.clock = clock;
    }

    /**
     * {@link Propagation#MANDATORY}: a notification is always the consequence of another change (a reminder
     * recorded, a request accepted…), so it must commit or roll back with that change. Created in a transaction of
     * its own, a notification could remain for a change that was rolled back, or a job run again could create a
     * second one (SPEC §7.3).
     *
     * <p>An e-mailed kind (BR-NT-2) also publishes {@link NotificationEmailRequested}. Spring holds it until this
     * transaction ends and hands it to {@link NotificationEmailListener} only if it commits, so a rolled-back
     * reminder sends no e-mail and the slow SMTP conversation never runs while the caller's locks are held.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void notify(long userId, NotificationType type, String content, Instant now) {
        Notification saved = notifications.save(Notification.create(userId, type, content, now));
        if (type.isEmailed()) {
            events.publishEvent(new NotificationEmailRequested(saved.getId(), userId, type, content));
        }
    }

    /** BR-NT-1, BR-NT-5: the caller's notifications, newest first, cursor-paged. */
    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(long me, String cursor) {
        Cursor.Position after = Cursor.decode(cursor);
        Instant afterCreatedAt = after == null ? null : after.createdAt();
        long afterId = after == null ? 0 : after.id();
        // One extra row tells whether another page exists.
        List<Notification> rows = notifications.findPage(me, afterCreatedAt, afterId, Limit.of(limits.pageSize() + 1));
        List<Notification> page = rows.subList(0, Math.min(rows.size(), limits.pageSize()));
        List<NotificationResponse> items =
                page.stream().map(NotificationService::view).toList();
        if (rows.size() <= limits.pageSize()) {
            return PageResponse.last(items);
        }
        Notification last = page.getLast();
        return PageResponse.withNext(items, Cursor.encode(last.getCreatedAt(), last.getId()));
    }

    /** BR-NT-5: the number on the bell, with when to ask again. */
    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount(long me) {
        return new UnreadCountResponse(
                notifications.countByUserIdAndReadAtIsNull(me),
                properties.pollInterval().toMillis());
    }

    /**
     * BR-NT-5: one notification read. Reading it again changes nothing (the first reading time stays); someone
     * else's notification is answered like a missing one (SPEC §7.1). The conditional update decides alone, so it is
     * the first statement and no lock is taken before it.
     */
    @Transactional
    public void markRead(long me, long notificationId) {
        Instant now = DatabaseTime.now(clock);
        if (notifications.markRead(notificationId, me, now) == 0
                && !notifications.existsByIdAndUserId(notificationId, me)) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
    }

    /**
     * BR-NT-5 "read all", up to the largest notification id on the caller's screen ({@code upToId}): one arriving at
     * the same moment keeps its unread mark.
     *
     * <p>{@code READ_COMMITTED}: this {@code UPDATE} scans a range of {@code idx_notification_user_read}. Under the
     * default REPEATABLE READ, InnoDB would also lock the gaps of that range, so a pairing transaction inserting a
     * notification for this person (while holding its users and pair_request locks) would wait until "read all"
     * commits. READ_COMMITTED locks only the rows it changes.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReadAllResponse markAllRead(long me, long upToId) {
        return new ReadAllResponse(notifications.markAllRead(me, upToId, DatabaseTime.now(clock)));
    }

    private static NotificationResponse view(Notification n) {
        return new NotificationResponse(
                n.getId(), n.getType(), n.getContent(), n.getCreatedAt(), n.getReadAt() != null);
    }
}
