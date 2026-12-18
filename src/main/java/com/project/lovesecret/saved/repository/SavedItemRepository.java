package com.project.lovesecret.saved.repository;

import com.project.lovesecret.saved.api.SourceType;
import com.project.lovesecret.saved.entity.SavedItem;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Saved items. Every query names the owner, and the couple where it reads a person's list, so nobody
 * reads or removes someone else's copy (SPEC §7.1).
 */
public interface SavedItemRepository extends JpaRepository<SavedItem, Long> {

    /** "Đã lưu" page: most recently saved first, strictly after the cursor position (if any). */
    @Query("""
            select s from SavedItem s
            where s.ownerId = :ownerId and s.coupleId = :coupleId
              and (:afterSavedAt is null or s.savedAt < :afterSavedAt
                   or (s.savedAt = :afterSavedAt and s.id < :afterId))
            order by s.savedAt desc, s.id desc
            """)
    List<SavedItem> findPage(
            @Param("ownerId") long ownerId,
            @Param("coupleId") long coupleId,
            @Param("afterSavedAt") Instant afterSavedAt,
            @Param("afterId") long afterId,
            Limit limit);

    Optional<SavedItem> findByIdAndOwnerIdAndCoupleId(long id, long ownerId, long coupleId);

    /** Unsave (BR-SV-2). @return 0 when the item is not the caller's (or is already gone) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from SavedItem s where s.id = :id and s.ownerId = :ownerId and s.coupleId = :coupleId")
    int deleteOwn(@Param("id") long id, @Param("ownerId") long ownerId, @Param("coupleId") long coupleId);

    /** Which of {@code sourceIds} the owner saved, through {@code uk_saved_item_owner_source}. */
    @Query("""
            select s.sourceId as sourceId, s.id as id from SavedItem s
            where s.ownerId = :ownerId and s.sourceType = :type and s.sourceId in :sourceIds
            """)
    List<SavedSourceRow> findSaved(
            @Param("ownerId") long ownerId,
            @Param("type") SourceType type,
            @Param("sourceIds") Collection<Long> sourceIds);

    boolean existsByOwnerIdAndSourceTypeAndSourceId(long ownerId, SourceType sourceType, long sourceId);

    /** An original and the saved item copied from it. */
    interface SavedSourceRow {
        Long getSourceId();

        Long getId();
    }

    /**
     * BR-BR-4: the copies {@code ownerId} saved in the couple, for their archive. A projection, not entities (runs
     * in the ENDED transaction of {@code breakup}).
     */
    @Query("""
            select i.sourceType as sourceType, i.authorId as authorId, i.title as title, i.content as content,
                   i.writtenAt as writtenAt
            from SavedItem i
            where i.coupleId = :coupleId and i.ownerId = :ownerId
            order by i.writtenAt, i.id""")
    List<ArchiveRow> findArchiveRows(@Param("coupleId") long coupleId, @Param("ownerId") long ownerId);

    interface ArchiveRow {
        SourceType getSourceType();

        long getAuthorId();

        String getTitle();

        String getContent();

        Instant getWrittenAt();
    }

    /**
     * BR-BR-5: every row of an ENDED couple. Runs in the ENDED transaction of {@code breakup} (another module): flush,
     * never clear (persistence.md).
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from SavedItem x where x.coupleId = :coupleId")
    int deleteByCoupleId(@Param("coupleId") long coupleId);
}
