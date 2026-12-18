package com.project.lovesecret.diary.repository;

import com.project.lovesecret.diary.entity.DiaryEntry;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Diary entries. Every query filters on the caller's couple, so another couple's pages read as missing
 * (404, SPEC §7.1). A page is DRAFT while {@code publish_at} is null, PUBLISHED once {@code publish_at <= now}
 * (SPEC 4.3, the same rule as {@link DiaryEntry#state}).
 */
public interface DiaryEntryRepository extends JpaRepository<DiaryEntry, Long> {

    /**
     * BR-DI-6: the caller's timeline, newest first, strictly after the cursor position (if any): their own
     * EDITABLE and PUBLISHED pages, the partner's only once PUBLISHED; DRAFT pages are listed by
     * {@link #findDrafts} instead (BR-DI-8). Reads {@code idx_diary_entry_timeline}.
     */
    @Query("""
            select e from DiaryEntry e
            where e.coupleId = :coupleId and e.publishAt is not null
              and (e.authorId = :me or e.publishAt <= :now)
              and (:afterWrittenAt is null or e.writtenAt < :afterWrittenAt
                   or (e.writtenAt = :afterWrittenAt and e.id < :afterId))
            order by e.writtenAt desc, e.id desc
            """)
    List<DiaryEntry> findTimeline(
            @Param("coupleId") long coupleId,
            @Param("me") long me,
            @Param("now") Instant now,
            @Param("afterWrittenAt") Instant afterWrittenAt,
            @Param("afterId") long afterId,
            Limit limit);

    /**
     * BR-DI-8: the caller's own DRAFT pages ("Đang viết"), newest first, after the cursor position (if any).
     * Reads {@code idx_diary_entry_author_id}: a person has only a few drafts.
     */
    @Query("""
            select e from DiaryEntry e
            where e.coupleId = :coupleId and e.authorId = :me and e.publishAt is null
              and (:afterWrittenAt is null or e.writtenAt < :afterWrittenAt
                   or (e.writtenAt = :afterWrittenAt and e.id < :afterId))
            order by e.writtenAt desc, e.id desc
            """)
    List<DiaryEntry> findDrafts(
            @Param("coupleId") long coupleId,
            @Param("me") long me,
            @Param("afterWrittenAt") Instant afterWrittenAt,
            @Param("afterId") long afterId,
            Limit limit);

    Optional<DiaryEntry> findByIdAndCoupleId(long id, long coupleId);

    /**
     * Edit, withdraw, publish, redraft and submit: exclusive lock on the page until the transaction ends ({@code FOR UPDATE}), so a
     * save of the same page (which holds {@link #findByIdAndCoupleIdForShare}) waits or is waited for
     * (SPEC §7.2, DATA-MODEL §3.6). Must be the first read of the page in the transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from DiaryEntry e where e.id = :id and e.coupleId = :coupleId")
    Optional<DiaryEntry> findByIdAndCoupleIdForUpdate(@Param("id") long id, @Param("coupleId") long coupleId);

    /** Saving: shared lock on the page until the transaction ends ({@code FOR SHARE}), see above. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select e from DiaryEntry e where e.id = :id and e.coupleId = :coupleId")
    Optional<DiaryEntry> findByIdAndCoupleIdForShare(@Param("id") long id, @Param("coupleId") long coupleId);

    /** BR-SV-3: which of {@code ids} still exist in the couple. */
    @Query("select e.id from DiaryEntry e where e.coupleId = :coupleId and e.id in :ids")
    List<Long> findExistingIds(@Param("coupleId") long coupleId, @Param("ids") Collection<Long> ids);

    /**
     * BR-BR-4: the author's pages in every state, for their archive. A projection, not entities: it runs in the
     * ENDED transaction of {@code breakup} and must leave its persistence context alone.
     */
    @Query("""
            select e.content as content, e.writtenAt as writtenAt, e.publishAt as publishAt from DiaryEntry e
            where e.coupleId = :coupleId and e.authorId = :authorId
            order by e.writtenAt, e.id""")
    List<ArchiveRow> findArchiveRows(@Param("coupleId") long coupleId, @Param("authorId") long authorId);

    interface ArchiveRow {
        String getContent();

        Instant getWrittenAt();

        /** {@code null} for a DRAFT (§4.3). */
        Instant getPublishAt();
    }

    /**
     * BR-BR-5: every row of an ENDED couple. Runs in the ENDED transaction of {@code breakup} (another module): flush,
     * never clear (persistence.md).
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from DiaryEntry x where x.coupleId = :coupleId")
    int deleteByCoupleId(@Param("coupleId") long coupleId);
}
