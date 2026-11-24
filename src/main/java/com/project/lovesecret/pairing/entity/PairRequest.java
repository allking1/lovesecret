package com.project.lovesecret.pairing.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

/**
 * A pair request (SPEC 5.1, §4.1). Linked to the two users, not to a code (BR-PC-2).
 *
 * <p>Status changes are conditional {@code UPDATE}s in {@code PairRequestRepository}, never saves of
 * this entity: accept, decline, cancel and the expiry job may race, and only the one whose
 * {@code WHERE status = 'PENDING' …} still matches wins (SPEC §7.2).
 */
@Entity
@Table(name = "pair_request")
public class PairRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sender_id", nullable = false, updatable = false)
    private long senderId;

    @Column(name = "receiver_id", nullable = false, updatable = false)
    private long receiverId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private PairRequestStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    protected PairRequest() {
        // for JPA
    }

    private PairRequest(long senderId, long receiverId, Instant createdAt) {
        if (senderId == receiverId) {
            throw new IllegalArgumentException("A request goes to someone else");
        }
        this.senderId = senderId;
        this.receiverId = receiverId;
        this.status = PairRequestStatus.PENDING;
        this.createdAt = createdAt;
    }

    /** A new PENDING request; every BR-PR-1…6/12/13 check is done by the caller under lock. */
    public static PairRequest send(long senderId, long receiverId, Instant now) {
        return new PairRequest(senderId, receiverId, now);
    }

    /** BR-PR-8: overdue from {@code createdAt + ttl} on (inclusive), whether or not the job ran. */
    public boolean isOverdue(Instant now, Duration ttl) {
        return !now.isBefore(expiresAt(ttl));
    }

    /** The stored status, with an overdue PENDING request reported as EXPIRED (SPEC §7.3). */
    public PairRequestStatus effectiveStatus(Instant now, Duration ttl) {
        return effectiveStatusOf(status, now, ttl);
    }

    /**
     * Same, for a status read from the database after this entity was loaded (it may be newer than
     * {@code status}). {@code createdAt} never changes, so this entity still knows the deadline.
     */
    public PairRequestStatus effectiveStatusOf(PairRequestStatus latest, Instant now, Duration ttl) {
        return latest == PairRequestStatus.PENDING && isOverdue(now, ttl) ? PairRequestStatus.EXPIRED : latest;
    }

    public Instant expiresAt(Duration ttl) {
        return createdAt.plus(ttl);
    }

    public boolean isSentBy(long userId) {
        return senderId == userId;
    }

    public boolean isReceivedBy(long userId) {
        return receiverId == userId;
    }

    /** The other person, seen from {@code userId} (sender or receiver). */
    public long counterpartOf(long userId) {
        if (isSentBy(userId)) {
            return receiverId;
        }
        if (isReceivedBy(userId)) {
            return senderId;
        }
        throw new IllegalArgumentException("user " + userId + " is not part of request " + id);
    }

    public Long getId() {
        return id;
    }

    public long getSenderId() {
        return senderId;
    }

    public long getReceiverId() {
        return receiverId;
    }

    public PairRequestStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }
}
