package com.project.lovesecret.status.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

/**
 * A person's current Status (SPEC 5.4). One row per person, overwritten by the next one (BR-ST-3).
 * Written only by {@code StatusRepository.upsert}; expiry is derived from {@code setAt}, never stored.
 */
@Entity
@Table(name = "status")
public class Status {

    @Id
    @Column(name = "user_id")
    private long userId;

    @Column(name = "couple_id", nullable = false)
    private long coupleId;

    @Column(nullable = false, length = 60)
    private String content;

    @Column(name = "set_at", nullable = false)
    private Instant setAt;

    protected Status() {}

    private Status(long userId, long coupleId, String content, Instant setAt) {
        this.userId = userId;
        this.coupleId = coupleId;
        this.content = content;
        this.setAt = setAt;
    }

    public static Status of(long userId, long coupleId, String content, Instant setAt) {
        return new Status(userId, coupleId, content, setAt);
    }

    /** BR-ST-2: gone from {@code setAt + ttl} on. */
    public Instant expiresAt(Duration ttl) {
        return setAt.plus(ttl);
    }

    /** BR-ST-2: the one rule for "still shown", to both people. */
    public boolean isVisibleAt(Instant now, Duration ttl) {
        return now.isBefore(expiresAt(ttl));
    }

    /** Queries keep rows with {@code set_at > cutoff}; equivalent to {@link #isVisibleAt}. */
    public static Instant visibilityCutoff(Instant now, Duration ttl) {
        return now.minus(ttl);
    }

    public long getUserId() {
        return userId;
    }

    public long getCoupleId() {
        return coupleId;
    }

    public String getContent() {
        return content;
    }

    public Instant getSetAt() {
        return setAt;
    }
}
