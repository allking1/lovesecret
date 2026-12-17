package com.project.lovesecret.notification.entity;

import com.project.lovesecret.notification.api.NotificationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * A notification of one person (SPEC 5.8): a kind and a ready-made sentence, nothing pointing back at the data
 * that caused it, so it survives that data and the couple (BR-NT-4).
 */
@Entity
@Table(name = "notification")
public class Notification {

    /** Length of the {@code content} column (DATA-MODEL §3.15). Texts are written by the server, not users. */
    public static final int MAX_CONTENT_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationType type;

    @Column(nullable = false, length = MAX_CONTENT_LENGTH)
    private String content;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** {@code null} while unread; set once, by the first "mark as read" (BR-NT-5). */
    @Column(name = "read_at")
    private Instant readAt;

    protected Notification() {}

    private Notification(long userId, NotificationType type, String content, Instant createdAt) {
        this.userId = userId;
        this.type = type;
        this.content = content;
        this.createdAt = createdAt;
    }

    /** A new, unread notification. The text is built by the server, so too long a text is a bug. */
    public static Notification create(long userId, NotificationType type, String content, Instant now) {
        if (content.codePointCount(0, content.length()) > MAX_CONTENT_LENGTH) {
            throw new IllegalArgumentException("notification text longer than " + MAX_CONTENT_LENGTH);
        }
        return new Notification(userId, type, content, now);
    }

    public Long getId() {
        return id;
    }

    public long getUserId() {
        return userId;
    }

    public NotificationType getType() {
        return type;
    }

    public String getContent() {
        return content;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getReadAt() {
        return readAt;
    }
}
