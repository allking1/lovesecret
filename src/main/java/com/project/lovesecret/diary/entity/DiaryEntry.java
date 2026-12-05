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
 * A page of the couple's shared diary (SPEC 4.3, 5.3). No status is stored, only the moment the page turns
 * public ({@code publishAt}): DRAFT while it has none, EDITABLE while {@code now < publishAt}, PUBLISHED from
 * then on (BR-DI-2, BR-DI-3, BR-DI-7, BR-DI-8). So a job is never needed to make a page public on time.
 *
 * <p>Every change happens while the page is not PUBLISHED and sets {@code updatedAt}, and a change is never
 * dated before the previous one ({@link #changeMoment}). Two facts follow that the service relies on: a page
 * published by "Đăng ngay" has {@code publishAt == updatedAt}, one published by its 5 minutes running out has
 * {@code updatedAt < publishAt} ({@link #wasPublishedEarly}).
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

    /** When the page was written, or posted again after a rewrite (BR-DI-8): the timeline order (BR-DI-6). */
    @Column(name = "written_at", nullable = false)
    private Instant writtenAt;

    /** When the page turns (or turned) PUBLISHED; {@code null} while DRAFT. */
    @Column(name = "publish_at")
    private Instant publishAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DiaryEntry() {}

    private DiaryEntry(long coupleId, long authorId, String content, Instant now, Instant publishAt) {
        this.coupleId = coupleId;
        this.authorId = authorId;
        this.content = content;
        this.writtenAt = now;
        this.publishAt = publishAt;
        this.updatedAt = now;
    }

    /** BR-DI-1/2: a new page, EDITABLE for {@code window}. {@code content} already normalized (SPEC §6). */
    public static DiaryEntry write(long coupleId, long authorId, String content, Instant now, Duration window) {
        return new DiaryEntry(coupleId, authorId, content, now, now.plus(window));
    }

    /**
     * BR-DI-8 "Lưu nháp" from the composer: a new page that starts as DRAFT, with no countdown, exactly as if
     * it had been written and rewritten at once. {@code content} already normalized (SPEC §6).
     */
    public static DiaryEntry draft(long coupleId, long authorId, String content, Instant now) {
        return new DiaryEntry(coupleId, authorId, content, now, null);
    }

    /** SPEC 4.3: the one rule for the state; PUBLISHED exactly at {@code publishAt}. */
    public DiaryEntryState state(Instant now) {
        if (publishAt == null) {
            return DiaryEntryState.DRAFT;
        }
        return now.isBefore(publishAt) ? DiaryEntryState.EDITABLE : DiaryEntryState.PUBLISHED;
    }

    public boolean isPublished(Instant now) {
        return state(now) == DiaryEntryState.PUBLISHED;
    }

    /**
     * BR-DI-3: the moment a change requested at {@code now} is judged at. Normally {@code now}, the time the
     * request arrived, even if it then waited for the row lock. But never before the page's last change: a
     * request that arrived before "Đăng ngay" in another tab and waited behind it must see the page PUBLISHED,
     * not change a page the partner may already have read (SPEC §7.2).
     */
    public Instant changeMoment(Instant now) {
        return now.isBefore(updatedAt) ? updatedAt : now;
    }

    /** Whether the PUBLISHED page got there by "Đăng ngay" rather than by its 5 minutes running out. */
    public boolean wasPublishedEarly() {
        return publishAt != null && publishAt.equals(updatedAt);
    }

    public boolean isWrittenBy(long userId) {
        return authorId == userId;
    }

    /** BR-DI-2, BR-DI-8: new text, same state; the 5 minutes are not extended. */
    public void edit(String newContent, Instant at) {
        requireNotPublished(at);
        this.content = newContent;
        this.updatedAt = at;
    }

    /** BR-DI-7 "Đăng ngay": PUBLISHED from {@code at}, skipping the rest of the 5 minutes. */
    public void publish(Instant at) {
        requireNotPublished(at);
        this.publishAt = at;
        this.updatedAt = at;
    }

    /** BR-DI-8 "Viết lại": back to DRAFT, the countdown stops. */
    public void redraft(Instant at) {
        requireNotPublished(at);
        this.publishAt = null;
        this.updatedAt = at;
    }

    /**
     * BR-DI-8 "Đăng": the final text, written at {@code at}, EDITABLE for a fresh {@code window} (so it moves to
     * the top of the timeline).
     */
    public void submit(String newContent, Instant at, Duration window) {
        requireNotPublished(at);
        this.content = newContent;
        this.writtenAt = at;
        this.publishAt = at.plus(window);
        this.updatedAt = at;
    }

    /**
     * The service checks author, state and "saved by the partner" first and answers the user; this guard only
     * stops a bug from changing a PUBLISHED page or dating a change before the previous one.
     */
    private void requireNotPublished(Instant at) {
        if (at.isBefore(updatedAt)) {
            throw new IllegalStateException("A change cannot be dated before the previous one");
        }
        if (isPublished(at)) {
            throw new IllegalStateException("A PUBLISHED diary entry cannot change");
        }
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

    public Instant getWrittenAt() {
        return writtenAt;
    }

    /** {@code null} while DRAFT. */
    public Instant getPublishAt() {
        return publishAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
