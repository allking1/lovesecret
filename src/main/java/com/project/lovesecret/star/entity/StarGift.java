package com.project.lovesecret.star.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * One gift of stars from one person to the other (SPEC 5.5). Never changed or deleted (BR-SG-4), so it has no
 * method that changes state.
 */
@Entity
@Table(name = "star_gift")
public class StarGift {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "couple_id", nullable = false)
    private long coupleId;

    @Column(name = "giver_id", nullable = false)
    private long giverId;

    @Column(name = "receiver_id", nullable = false)
    private long receiverId;

    @Column(nullable = false)
    private int amount;

    @Column(nullable = false, length = 200)
    private String message;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected StarGift() {}

    private StarGift(long coupleId, long giverId, long receiverId, int amount, String message, Instant now) {
        this.coupleId = coupleId;
        this.giverId = giverId;
        this.receiverId = receiverId;
        this.amount = amount;
        this.message = message;
        this.createdAt = now;
    }

    /**
     * BR-SG-1: a gift to the other person. The service has already normalized {@code message} (SPEC §6) and counted
     * {@code amount} against the daily limit (BR-SG-2).
     */
    public static StarGift give(long coupleId, long giverId, long receiverId, int amount, String message, Instant now) {
        if (giverId == receiverId) {
            throw new IllegalArgumentException("a gift goes to the other person");
        }
        if (amount < 1) {
            throw new IllegalArgumentException("a gift has at least one star");
        }
        return new StarGift(coupleId, giverId, receiverId, amount, message, now);
    }

    public boolean isGivenBy(long userId) {
        return giverId == userId;
    }

    public Long getId() {
        return id;
    }

    public long getCoupleId() {
        return coupleId;
    }

    public long getGiverId() {
        return giverId;
    }

    public long getReceiverId() {
        return receiverId;
    }

    public int getAmount() {
        return amount;
    }

    public String getMessage() {
        return message;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
