package com.project.lovesecret.pairing.repository;

import com.project.lovesecret.pairing.entity.Couple;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * The couple row. Breakup, restore and ENDED are conditional updates (DATA-MODEL §5) run inside the transaction of
 * {@code breakup} (another module): they only flush, never clear the persistence context (persistence.md), and
 * what is read back is read with projections, not entities, so nothing stale is used.
 */
public interface CoupleRepository extends JpaRepository<Couple, Long> {

    /**
     * Share-locks the couple row ({@code FOR SHARE}) until the transaction ends: the write fence of
     * SPEC §7.2. A locking read always returns the latest committed row, even under REPEATABLE READ.
     * Returns a projection, not the entity: an entity already in the persistence context would come back
     * as the old object in memory, not the row just read under the lock.
     *
     * @param cutoff {@code PauseWindow.cutoff(now)}: a PAUSED couple paused at or before it is over
     */
    @Query(value = """
                    SELECT user1_id AS user1Id, user2_id AS user2Id, status AS status, paused_by_id AS pausedById,
                           (status = 'PAUSED' AND paused_at <= :cutoff) AS overdue
                    FROM couple WHERE id = :id FOR SHARE""", nativeQuery = true)
    Optional<LockedCouple> lockForShare(@Param("id") long id, @Param("cutoff") Instant cutoff);

    /** The couple row as read under {@link #lockForShare}. */
    interface LockedCouple {
        long getUser1Id();

        long getUser2Id();

        String getStatus();

        Long getPausedById();

        /** 1 when PAUSED and past its window (BR-BR-3: counts as ENDED even before the job), else 0. */
        int getOverdue();

        default boolean hasMember(long userId) {
            return getUser1Id() == userId || getUser2Id() == userId;
        }

        default boolean pastWindow() {
            return getOverdue() == 1;
        }
    }

    /**
     * BR-BR-1: ACTIVE → PAUSED. Takes the row's exclusive lock directly, with no share lock before it: two people
     * pressing at once would both hold a share lock and both wait to upgrade it (deadlock, DATA-MODEL §3.3). This
     * way the second waits, then finds PAUSED and changes 0 rows. Waits for every write holding the share lock of
     * {@code CoupleApi.lockForWrite}, and every later write sees PAUSED (SPEC §7.2).
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            update Couple c set c.status = com.project.lovesecret.pairing.entity.CoupleStatus.PAUSED,
                                c.pausedAt = :now, c.pausedById = :me
            where c.id = :id and c.status = com.project.lovesecret.pairing.entity.CoupleStatus.ACTIVE
              and (c.user1Id = :me or c.user2Id = :me)""")
    int pause(@Param("id") long id, @Param("me") long me, @Param("now") Instant now);

    /**
     * BR-BR-3: PAUSED → ACTIVE by the person who pressed "Chia tay", while {@code paused_at > cutoff}. The exact
     * opposite of {@link #markEnded}'s {@code paused_at <= cutoff}, so a restore at the deadline and the job have one
     * outcome only (SPEC §7.2).
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            update Couple c set c.status = com.project.lovesecret.pairing.entity.CoupleStatus.ACTIVE,
                                c.pausedAt = null, c.pausedById = null
            where c.id = :id and c.status = com.project.lovesecret.pairing.entity.CoupleStatus.PAUSED
              and c.pausedById = :me and c.pausedAt > :cutoff""")
    int restore(@Param("id") long id, @Param("me") long me, @Param("cutoff") Instant cutoff);

    /**
     * PAUSED → ENDED once over (BR-BR-4). {@code ended_at} is when the couple really ended, {@code paused_at} plus
     * the pause duration, not when this ran: a job running late must not move the end (or the archives' order).
     * {@code paused_at} and {@code paused_by_id} stay as a record.
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
                    UPDATE couple SET status = 'ENDED', ended_at = paused_at + INTERVAL :pauseMicros MICROSECOND
                    WHERE id = :id AND status = 'PAUSED' AND paused_at <= :cutoff""", nativeQuery = true)
    int markEnded(@Param("id") long id, @Param("cutoff") Instant cutoff, @Param("pauseMicros") long pauseMicros);

    /** The members and dates of a couple, read fresh (a projection) after one of the updates above. */
    @Query("""
            select c.user1Id as user1Id, c.user2Id as user2Id, c.createdAt as createdAt, c.endedAt as endedAt
            from Couple c where c.id = :id""")
    Optional<CoupleDates> findDatesById(@Param("id") long id);

    interface CoupleDates {
        long getUser1Id();

        long getUser2Id();

        Instant getCreatedAt();

        Instant getEndedAt();
    }

    /** The job's work list: PAUSED and over, ascending id (index {@code idx_couple_status_paused_at}). */
    @Query("""
            select c.id from Couple c
            where c.status = com.project.lovesecret.pairing.entity.CoupleStatus.PAUSED and c.pausedAt <= :cutoff
              and c.id > :afterId
            order by c.id""")
    List<Long> findOverdueIds(@Param("cutoff") Instant cutoff, @Param("afterId") long afterId, Limit limit);
}
