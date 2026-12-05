package com.project.lovesecret.event.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A reminder already sent: one per (event, milestone, days before), enforced by
 * {@code uk_event_reminder_event_milestone_days} (BR-EV-9). Deleted with its event (ON DELETE CASCADE).
 */
@Entity
@Table(name = "event_reminder")
public class EventReminder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_id", nullable = false)
    private long eventId;

    @Column(name = "milestone_date", nullable = false)
    private LocalDate milestoneDate;

    /** TINYINT in the table (3 or 1); declared so schema validation accepts an {@code int} field. */
    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(name = "days_before", nullable = false)
    private int daysBefore;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected EventReminder() {}

    private EventReminder(long eventId, LocalDate milestoneDate, int daysBefore, Instant createdAt) {
        this.eventId = eventId;
        this.milestoneDate = milestoneDate;
        this.daysBefore = daysBefore;
        this.createdAt = createdAt;
    }

    public static EventReminder record(long eventId, LocalDate milestoneDate, int daysBefore, Instant now) {
        return new EventReminder(eventId, milestoneDate, daysBefore, now);
    }

    public Long getId() {
        return id;
    }

    public long getEventId() {
        return eventId;
    }

    public LocalDate getMilestoneDate() {
        return milestoneDate;
    }

    public int getDaysBefore() {
        return daysBefore;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
