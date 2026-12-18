package com.project.lovesecret.status.repository;

import com.project.lovesecret.status.entity.Status;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StatusRepository extends JpaRepository<Status, Long> {

    /**
     * Sets the person's Status in one atomic statement (BR-ST-2, BR-ST-3). "Find, then save" would let
     * two first writes both insert and one fail on the primary key; here the later one overwrites.
     * {@code AS new} is MySQL 8.0.19+ syntax replacing the deprecated {@code VALUES()}.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            value = "INSERT INTO status (user_id, couple_id, content, set_at)"
                    + " VALUES (:userId, :coupleId, :content, :setAt) AS new"
                    + " ON DUPLICATE KEY UPDATE couple_id = new.couple_id, content = new.content, set_at = new.set_at",
            nativeQuery = true)
    int upsert(long userId, long coupleId, String content, Instant setAt);

    /** The owner's row, whichever couple wrote it: also clears a row left from an older couple. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("DELETE FROM Status s WHERE s.userId = :userId")
    int deleteOwn(long userId);

    /** At most two rows: the couple's Statuses not yet expired (BR-ST-2). */
    @Query("SELECT s FROM Status s WHERE s.coupleId = :coupleId AND s.setAt > :cutoff")
    List<Status> findVisible(long coupleId, Instant cutoff);

    /**
     * BR-BR-5: every row of an ENDED couple. Runs in the ENDED transaction of {@code breakup} (another module): flush,
     * never clear (persistence.md).
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from Status x where x.coupleId = :coupleId")
    int deleteByCoupleId(@Param("coupleId") long coupleId);
}
