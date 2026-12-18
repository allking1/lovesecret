package com.project.lovesecret.breakup.repository;

import com.project.lovesecret.breakup.entity.Archive;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ArchiveRepository extends JpaRepository<Archive, Long> {

    /** BR-BR-7: someone else's archive is answered like a missing one (§7.1). */
    Optional<Archive> findByIdAndOwnerId(long id, long ownerId);

    /**
     * The owner's archives, most recently ended first, after the cursor {@code (endedAt, id)}; {@code afterEndedAt}
     * {@code null} for the first page (index {@code idx_archive_list}).
     */
    @Query("""
            select a from Archive a
            where a.ownerId = :ownerId
              and (:afterEndedAt is null or a.endedAt < :afterEndedAt
                   or (a.endedAt = :afterEndedAt and a.id < :afterId))
            order by a.endedAt desc, a.id desc""")
    List<Archive> findPage(
            @Param("ownerId") long ownerId,
            @Param("afterEndedAt") Instant afterEndedAt,
            @Param("afterId") long afterId,
            Limit limit);
}
