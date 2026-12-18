package com.project.lovesecret.breakup.repository;

import com.project.lovesecret.breakup.api.ArchiveItemType;
import com.project.lovesecret.breakup.entity.ArchiveItem;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ArchiveItemRepository extends JpaRepository<ArchiveItem, Long> {

    /**
     * One tab of an archive, oldest written first (decision of 18/12/2026: read like the notebook it was), after
     * the cursor {@code (writtenAt, id)}; {@code afterWrittenAt} {@code null} for the first page (index
     * {@code idx_archive_item_tab}).
     */
    @Query("""
            select i from ArchiveItem i
            where i.archiveId = :archiveId and i.itemType = :type
              and (:afterWrittenAt is null or i.writtenAt > :afterWrittenAt
                   or (i.writtenAt = :afterWrittenAt and i.id > :afterId))
            order by i.writtenAt, i.id""")
    List<ArchiveItem> findPage(
            @Param("archiveId") long archiveId,
            @Param("type") ArchiveItemType type,
            @Param("afterWrittenAt") Instant afterWrittenAt,
            @Param("afterId") long afterId,
            Limit limit);

    long countByArchiveIdAndItemType(long archiveId, ArchiveItemType itemType);
}
