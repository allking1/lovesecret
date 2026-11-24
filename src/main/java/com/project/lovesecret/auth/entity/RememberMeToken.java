package com.project.lovesecret.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

/**
 * A "remember me" login of one browser (BR-AC-6). The series identifies the browser and never
 * changes; the token behind it is replaced on every use. Rotation itself is a conditional UPDATE in
 * {@code RememberMeTokenRepository} so two tabs using the same token cannot both rotate it.
 */
@Entity
@Table(name = "remember_me_token")
public class RememberMeToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "series", nullable = false, length = 43, columnDefinition = "char(43)", updatable = false)
    private String series;

    @Column(name = "token_hash", nullable = false, length = 64, columnDefinition = "char(64)")
    private String tokenHash;

    @Column(name = "previous_token_hash", length = 64, columnDefinition = "char(64)")
    private String previousTokenHash;

    @Column(name = "rotated_at")
    private Instant rotatedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected RememberMeToken() {
        // for JPA
    }

    private RememberMeToken(Long userId, String series, String tokenHash, Instant now, Duration lifetime) {
        this.userId = userId;
        this.series = series;
        this.tokenHash = tokenHash;
        this.createdAt = now;
        this.expiresAt = now.plus(lifetime);
    }

    public static RememberMeToken issue(long userId, String series, String tokenHash, Instant now, Duration lifetime) {
        return new RememberMeToken(userId, series, tokenHash, now, lifetime);
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    /**
     * The presented token is the one this series had just before its last rotation, and that rotation
     * happened less than {@code grace} ago: a second tab racing the first, not a stolen token.
     */
    public boolean isRecentlyReplaced(String presentedHash, Instant now, Duration grace) {
        return presentedHash.equals(previousTokenHash) && rotatedAt != null && now.isBefore(rotatedAt.plus(grace));
    }

    public Long getUserId() {
        return userId;
    }
}
