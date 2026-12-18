package com.project.lovesecret.breakup.entity;

import com.project.lovesecret.breakup.api.ArchiveCopy;
import com.project.lovesecret.breakup.api.ArchiveItemState;
import com.project.lovesecret.breakup.api.ArchiveItemType;
import com.project.lovesecret.breakup.api.ArchiveOrigin;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** One diary page or Secret in an archive (BR-BR-4): a copy, never changed after it is created. */
@Entity
@Table(name = "archive_item")
public class ArchiveItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "archive_id", nullable = false, updatable = false)
    private long archiveId;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_type", nullable = false, length = 12, updatable = false)
    private ArchiveItemType itemType;

    @Enumerated(EnumType.STRING)
    @Column(name = "origin", nullable = false, length = 5, updatable = false)
    private ArchiveOrigin origin;

    @Column(name = "author_id", nullable = false, updatable = false)
    private long authorId;

    @Column(length = 100, updatable = false)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT", updatable = false)
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 10, updatable = false)
    private ArchiveItemState state;

    @Column(name = "written_at", nullable = false, updatable = false)
    private Instant writtenAt;

    protected ArchiveItem() {}

    private ArchiveItem(long archiveId, ArchiveCopy copy) {
        this.archiveId = archiveId;
        this.itemType = copy.type();
        this.origin = copy.origin();
        this.authorId = copy.authorId();
        this.title = copy.title();
        this.content = copy.content();
        this.state = copy.state();
        this.writtenAt = copy.writtenAt();
    }

    public static ArchiveItem of(long archiveId, ArchiveCopy copy) {
        return new ArchiveItem(archiveId, copy);
    }

    public Long getId() {
        return id;
    }

    public long getArchiveId() {
        return archiveId;
    }

    public ArchiveItemType getItemType() {
        return itemType;
    }

    public ArchiveOrigin getOrigin() {
        return origin;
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

    public ArchiveItemState getState() {
        return state;
    }

    public Instant getWrittenAt() {
        return writtenAt;
    }
}
