package com.project.lovesecret.saved.entity;

import com.project.lovesecret.saved.api.SavableCopy;
import com.project.lovesecret.saved.api.SourceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * A reader's copy of the partner's PUBLISHED diary entry or OPENED Secret (SPEC 5.9, BR-SV-1). A copy, not
 * a reference: it stays readable after the original is deleted (BR-SC-12) and goes into Archive on ENDED
 * (BR-BR-4). Never changed after it is created; unsaving deletes the row.
 */
@Entity
@Table(name = "saved_item")
public class SavedItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "couple_id", nullable = false)
    private long coupleId;

    @Column(name = "owner_id", nullable = false)
    private long ownerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 12)
    private SourceType sourceType;

    @Column(name = "source_id", nullable = false)
    private long sourceId;

    @Column(name = "author_id", nullable = false)
    private long authorId;

    @Column(length = 100)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "written_at", nullable = false)
    private Instant writtenAt;

    @Column(name = "saved_at", nullable = false)
    private Instant savedAt;

    protected SavedItem() {}

    private SavedItem(
            long ownerId, long coupleId, SourceType sourceType, long sourceId, SavableCopy copy, Instant savedAt) {
        this.ownerId = ownerId;
        this.coupleId = coupleId;
        this.sourceType = sourceType;
        this.sourceId = sourceId;
        this.authorId = copy.authorId();
        this.title = copy.title();
        this.content = copy.content();
        this.writtenAt = copy.writtenAt();
        this.savedAt = savedAt;
    }

    /** BR-SV-1: copies title, content, author and writing time of the original as they are now. */
    public static SavedItem copyOf(
            long ownerId, long coupleId, SourceType sourceType, long sourceId, SavableCopy copy, Instant savedAt) {
        return new SavedItem(ownerId, coupleId, sourceType, sourceId, copy, savedAt);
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

    public SourceType getSourceType() {
        return sourceType;
    }

    public long getSourceId() {
        return sourceId;
    }

    public long getAuthorId() {
        return authorId;
    }

    public String getTitle() {
        return title;
    }

    public String getContent() {
        return content;
    }

    public Instant getWrittenAt() {
        return writtenAt;
    }

    public Instant getSavedAt() {
        return savedAt;
    }
}
