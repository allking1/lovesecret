package com.project.lovesecret.notification.repository;

import com.project.lovesecret.notification.entity.Notification;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Notifications of one person (SPEC 5.8). Marking as read is a single conditional {@code UPDATE}: InnoDB locks the
 * rows while it changes them, and {@code read_at is null} keeps the first reading time, so no lock is taken before.
 */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /**
     * BR-NT-5: the person's notifications, newest first, strictly after the cursor position (if any). Uses
     * {@code idx_notification_user_created}.
     */
    @Query("""
            select n from Notification n
            where n.userId = :userId
              and (:afterCreatedAt is null or n.createdAt < :afterCreatedAt
                   or (n.createdAt = :afterCreatedAt and n.id < :afterId))
            order by n.createdAt desc, n.id desc
            """)
    List<Notification> findPage(
            @Param("userId") long userId,
            @Param("afterCreatedAt") Instant afterCreatedAt,
            @Param("afterId") long afterId,
            Limit limit);

    /** BR-NT-5: the number on the bell, asked every {@code notification.poll-interval}. Uses {@code idx_notification_user_read}. */
    long countByUserIdAndReadAtIsNull(long userId);

    boolean existsByIdAndUserId(long id, long userId);

    /**
     * BR-NT-5: one notification of {@code userId} read.
     *
     * @return 0 when it is already read, or is not theirs, or does not exist
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Notification n set n.readAt = :now
            where n.id = :id and n.userId = :userId and n.readAt is null
            """)
    int markRead(@Param("id") long id, @Param("userId") long userId, @Param("now") Instant now);

    /**
     * BR-NT-5 "read all": every unread notification of {@code userId} up to {@code upToId}, the newest one the person
     * has seen. One arriving meanwhile has a larger id and stays unread.
     *
     * @return how many changed
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Notification n set n.readAt = :now
            where n.userId = :userId and n.readAt is null and n.id <= :upToId
            """)
    int markAllRead(@Param("userId") long userId, @Param("upToId") long upToId, @Param("now") Instant now);
}
