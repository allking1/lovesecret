package com.project.lovesecret.diary.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

/**
 * A page of the couple's shared diary (SPEC 4.3, 5.3). No status is stored: the page is EDITABLE while
 * {@code now < createdAt + edit-window} and PUBLISHED from then on (BR-DI-2, BR-DI-3), so a job is never
 * needed to make it public on time.
 */
@Entity
@Table(name = "diary_entry")
public class DiaryEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "couple_id", nullable = false)
    private long coupleId;

    @Column(name = "author_id", nullable = false)
    private long authorId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DiaryEntry() {}

    private DiaryEntry(long coupleId, long authorId, String content, Instant now) {
        this.coupleId = coupleId;
        this.authorId = authorId;
        this.content = content;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** BR-DI-1: {@code content} already normalized (SPEC §6). */
    public static DiaryEntry write(long coupleId, long authorId, String content, Instant now) {
        return new DiaryEntry(coupleId, authorId, content, now);
    }

    /** BR-DI-2/3: the one rule for EDITABLE; PUBLISHED exactly at {@code createdAt + window}. */
    public boolean isEditable(Instant now, Duration window) {
        return now.isBefore(editableUntil(window));
    }

    public Instant editableUntil(Duration window) {
        return createdAt.plus(window);
    }

    /** Queries keep the partner's pages with {@code created_at <= cutoff}: the same rule as {@link #isEditable}. */
    public static Instant publishedCutoff(Instant now, Duration window) {
        return now.minus(window);
    }

    public boolean isWrittenBy(long userId) {
        return authorId == userId;
    }

    /**
     * BR-DI-2: only while EDITABLE. The service checks the author and the window first and answers the
     * user; this guard only stops a bug from changing a PUBLISHED page.
     */
    public void edit(String newContent, Instant now, Duration window) {
        if (!isEditable(now, window)) {
            throw new IllegalStateException("A PUBLISHED diary entry cannot change");
        }
        this.content = newContent;
        this.updatedAt = now;
    }

    public Long getId() {
        return id;
    }

    public long getCoupleId() {
        return coupleId;
    }

    public long getAuthorId() {
        return authorId;
    }

    public String getContent() {
        return content;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
