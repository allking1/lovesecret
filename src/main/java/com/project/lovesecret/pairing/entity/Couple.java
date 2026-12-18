package com.project.lovesecret.pairing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * Two users (SPEC §3, §4.2). Stored with {@code user1Id < user2Id} ({@code ck_couple_user_order}):
 * one way to store each pair, and the lock order "smaller id first". The breakup columns change only
 * through the conditional updates of {@code CoupleRepository} (DATA-MODEL §5).
 */
@Entity
@Table(name = "couple")
public class Couple {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user1_id", nullable = false, updatable = false)
    private long user1Id;

    @Column(name = "user2_id", nullable = false, updatable = false)
    private long user2Id;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private CoupleStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "paused_at")
    private Instant pausedAt;

    @Column(name = "paused_by_id")
    private Long pausedById;

    @Column(name = "ended_at")
    private Instant endedAt;

    protected Couple() {
        // for JPA
    }

    private Couple(long user1Id, long user2Id, Instant createdAt) {
        this.user1Id = user1Id;
        this.user2Id = user2Id;
        this.status = CoupleStatus.ACTIVE;
        this.createdAt = createdAt;
    }

    /** BR-PR-10: a new ACTIVE couple, in either argument order. */
    public static Couple create(long userA, long userB, Instant now) {
        if (userA == userB) {
            throw new IllegalArgumentException("A couple is two different users");
        }
        return new Couple(Math.min(userA, userB), Math.max(userA, userB), now);
    }

    public boolean hasMember(long userId) {
        return user1Id == userId || user2Id == userId;
    }

    public long partnerOf(long userId) {
        if (user1Id == userId) {
            return user2Id;
        }
        if (user2Id == userId) {
            return user1Id;
        }
        throw new IllegalArgumentException("user " + userId + " is not in couple " + id);
    }

    /** The first day of the couple in the business timezone. */
    public LocalDate startedOn(ZoneId zone) {
        return LocalDate.ofInstant(createdAt, zone);
    }

    /** The day the couple got together is day 1, the same way days are counted for events (BR-EV-3). */
    public long dayNumber(LocalDate today, ZoneId zone) {
        return ChronoUnit.DAYS.between(startedOn(zone), today) + 1;
    }

    public Long getId() {
        return id;
    }

    public long getUser1Id() {
        return user1Id;
    }

    public long getUser2Id() {
        return user2Id;
    }

    public CoupleStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getPausedAt() {
        return pausedAt;
    }

    public Long getPausedById() {
        return pausedById;
    }

    public Instant getEndedAt() {
        return endedAt;
    }
}
