package com.project.lovesecret.breakup.entity;

import com.project.lovesecret.pairing.api.EndedCouple;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * What one person keeps of a couple that ENDED (SPEC 5.7 BR-BR-4…7): read-only, created once by the ENDED scenario
 * and never changed. UNIQUE(couple, owner) makes a second run of the scenario fail instead of adding a copy.
 */
@Entity
@Table(name = "archive")
public class Archive {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private long ownerId;

    @Column(name = "couple_id", nullable = false, updatable = false)
    private long coupleId;

    @Column(name = "partner_id", nullable = false, updatable = false)
    private long partnerId;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "ended_at", nullable = false, updatable = false)
    private Instant endedAt;

    protected Archive() {}

    private Archive(long ownerId, EndedCouple couple) {
        this.ownerId = ownerId;
        this.coupleId = couple.coupleId();
        this.partnerId = couple.partnerOf(ownerId);
        this.startedAt = couple.startedAt();
        this.endedAt = couple.endedAt();
    }

    /** BR-BR-7: one archive per member of the couple that just ended. */
    public static Archive of(long ownerId, EndedCouple couple) {
        return new Archive(ownerId, couple);
    }

    public Long getId() {
        return id;
    }

    public long getOwnerId() {
        return ownerId;
    }

    public long getCoupleId() {
        return coupleId;
    }

    public long getPartnerId() {
        return partnerId;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }
}
