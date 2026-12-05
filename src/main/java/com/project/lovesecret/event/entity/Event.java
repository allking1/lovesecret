package com.project.lovesecret.event.entity;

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

/**
 * An important date of one person (SPEC 5.2), seen by that person only (BR-EV-1). Milestones are never
 * stored: they follow from {@code originDate}, {@code countType} and today, so changing the origin moves every
 * milestone at once (DATA-MODEL §3.4).
 */
@Entity
@Table(name = "event")
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "couple_id", nullable = false)
    private long coupleId;

    @Column(name = "owner_id", nullable = false)
    private long ownerId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "origin_date", nullable = false)
    private LocalDate originDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "count_type", nullable = false, length = 8)
    private EventCountType countType;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Event() {}

    private Event(
            long coupleId, long ownerId, String name, LocalDate originDate, EventCountType countType, Instant now) {
        this.coupleId = coupleId;
        this.ownerId = ownerId;
        this.name = name;
        this.originDate = originDate;
        this.countType = countType;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /**
     * BR-EV-2: a new event. The service has already normalized {@code name} (SPEC §6) and checked the origin
     * range (BR-EV-8).
     */
    public static Event create(
            long coupleId, long ownerId, String name, LocalDate originDate, EventCountType countType, Instant now) {
        return new Event(coupleId, ownerId, name, originDate, countType, now);
    }

    public boolean isOwnedBy(long userId) {
        return ownerId == userId;
    }

    /** BR-EV-2: a new name, already normalized. */
    public void rename(String newName, Instant now) {
        this.name = newName;
        this.updatedAt = now;
    }

    /** BR-EV-2: a new origin and/or way of counting; every milestone follows (BR-EV-4). */
    public void reschedule(LocalDate newOriginDate, EventCountType newCountType, Instant now) {
        this.originDate = newOriginDate;
        this.countType = newCountType;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public long getCoupleId() {
        return coupleId;
    }

    public long getOwnerId() {
        return ownerId;
    }

    public String getName() {
        return name;
    }

    public LocalDate getOriginDate() {
        return originDate;
    }

    public EventCountType getCountType() {
        return countType;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
