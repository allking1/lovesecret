package com.project.lovesecret.secret.repository;

import com.project.lovesecret.secret.entity.Secret;
import com.project.lovesecret.secret.entity.SecretStatus;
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
 * Secrets. Every query filters on the caller's couple, so another couple's Secrets read as missing (404, SPEC
 * §7.1). Whether the caller may see a row (BR-SC-1) is decided by {@code Secret.isVisibleTo}, or by
 * {@code sealedAt is not null} in the partner's list (the same rule: a price exactly when not PRIVATE).
 */
public interface SecretRepository extends JpaRepository<Secret, Long> {

    /**
     * The author's own Secrets in every state, newest written first, strictly after the cursor position (if any).
     * Reads {@code idx_secret_own_list}.
     */
    @Query("""
            select s from Secret s
            where s.coupleId = :coupleId and s.authorId = :me
              and (:afterCreatedAt is null or s.createdAt < :afterCreatedAt
                   or (s.createdAt = :afterCreatedAt and s.id < :afterId))
            order by s.createdAt desc, s.id desc
            """)
    List<Secret> findOwnPage(
            @Param("coupleId") long coupleId,
            @Param("me") long me,
            @Param("afterCreatedAt") Instant afterCreatedAt,
            @Param("afterId") long afterId,
            Limit limit);

    /**
     * BR-SC-1/2: the partner's SEALED and OPENED Secrets, most recently sealed first, strictly after the cursor
     * position (if any). Never PRIVATE ones. Reads {@code idx_secret_partner_list}.
     */
    @Query("""
            select s from Secret s
            where s.coupleId = :coupleId and s.authorId = :partnerId and s.sealedAt is not null
              and (:afterSealedAt is null or s.sealedAt < :afterSealedAt
                   or (s.sealedAt = :afterSealedAt and s.id < :afterId))
            order by s.sealedAt desc, s.id desc
            """)
    List<Secret> findPartnerPage(
            @Param("coupleId") long coupleId,
            @Param("partnerId") long partnerId,
            @Param("afterSealedAt") Instant afterSealedAt,
            @Param("afterId") long afterId,
            Limit limit);

    Optional<Secret> findByIdAndCoupleId(long id, long coupleId);

    /**
     * Every change (edit, price, withdraw, open, delete): exclusive lock on the row until the transaction ends
     * ({@code FOR UPDATE}), so two changes of one Secret queue, and a save (which holds
     * {@link #findByIdAndCoupleIdForShare}) waits or is waited for (SPEC §7.2, DATA-MODEL §3.11). Taken right after
     * the couple row, before the wallet.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Secret s where s.id = :id and s.coupleId = :coupleId")
    Optional<Secret> findByIdAndCoupleIdForUpdate(@Param("id") long id, @Param("coupleId") long coupleId);

    /** Saving: shared lock on the row until the transaction ends ({@code FOR SHARE}), see above. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select s from Secret s where s.id = :id and s.coupleId = :coupleId")
    Optional<Secret> findByIdAndCoupleIdForShare(@Param("id") long id, @Param("coupleId") long coupleId);

    /** BR-SV-3: which of {@code ids} still exist in the couple. */
    @Query("select s.id from Secret s where s.coupleId = :coupleId and s.id in :ids")
    List<Long> findExistingIds(@Param("coupleId") long coupleId, @Param("ids") Collection<Long> ids);

    /**
     * BR-BR-4: the author's Secrets in every state, for their archive; one they deleted is gone from the table, so
     * it is not here (BR-SC-12). A projection, not entities (runs in the ENDED transaction of {@code breakup}).
     */
    @Query("""
            select s.title as title, s.content as content, s.status as status, s.createdAt as createdAt from Secret s
            where s.coupleId = :coupleId and s.authorId = :authorId
            order by s.createdAt, s.id""")
    List<ArchiveRow> findArchiveRows(@Param("coupleId") long coupleId, @Param("authorId") long authorId);

    interface ArchiveRow {
        String getTitle();

        String getContent();

        SecretStatus getStatus();

        /** When the author wrote it: the writing time of an archive item (BR-SC-11). */
        Instant getCreatedAt();
    }

    /**
     * BR-BR-5: every row of an ENDED couple. Runs in the ENDED transaction of {@code breakup} (another module): flush,
     * never clear (persistence.md).
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from Secret x where x.coupleId = :coupleId")
    int deleteByCoupleId(@Param("coupleId") long coupleId);
}
