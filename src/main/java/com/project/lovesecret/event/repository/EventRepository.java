package com.project.lovesecret.event.repository;

import com.project.lovesecret.event.entity.Event;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Events. Every query a person triggers filters on {@code owner_id} = the caller and on their couple, so the
 * partner's events read as missing (BR-EV-1, 404 per SPEC §7.1). All of them read {@code idx_event_owner_id}.
 */
public interface EventRepository extends JpaRepository<Event, Long> {

    /** The list: at most {@code limits.events-per-user} rows, sorted by next milestone in Java (BR-EV-10). */
    List<Event> findAllByOwnerIdAndCoupleId(long ownerId, long coupleId);

    Optional<Event> findByIdAndOwnerIdAndCoupleId(long id, long ownerId, long coupleId);

    /** BR-EV-8 limit; called after the owner's {@code users} row is locked, so two creations count in turn. */
    long countByOwnerIdAndCoupleId(long ownerId, long coupleId);

    /**
     * Update, delete: exclusive lock on the event until the transaction ends, so a change and the reminder job
     * (which holds {@link #findByIdForUpdate}) run one after the other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Event e where e.id = :id and e.ownerId = :ownerId and e.coupleId = :coupleId")
    Optional<Event> findByIdAndOwnerIdAndCoupleIdForUpdate(
            @Param("id") long id, @Param("ownerId") long ownerId, @Param("coupleId") long coupleId);

    /** Reminder job: locks the event and re-reads it, as a user may just have changed or deleted it (BR-EV-9). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Event e where e.id = :id")
    Optional<Event> findByIdForUpdate(@Param("id") long id);

    /**
     * Reminder job: ids of events whose couple is ACTIVE (BR-BR-2: reminders pause while PAUSED), in id order
     * after {@code afterId}, one batch at a time (keyset paging). Native because {@code couple} belongs to
     * another module; this is only a filter, the decision is taken again under the couple lock (CoupleApi).
     */
    @Query(value = """
            SELECT e.id FROM event e
            JOIN couple c ON c.id = e.couple_id
            WHERE c.status = 'ACTIVE' AND e.id > :afterId
            ORDER BY e.id
            LIMIT :batchSize
            """, nativeQuery = true)
    List<Long> findIdsInActiveCouples(@Param("afterId") long afterId, @Param("batchSize") int batchSize);

    /**
     * BR-BR-5: every event of an ENDED couple; its reminders go with it ({@code ON DELETE CASCADE}). Runs in the ENDED transaction of {@code breakup} (another module): flush,
     * never clear (persistence.md).
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from Event x where x.coupleId = :coupleId")
    int deleteByCoupleId(@Param("coupleId") long coupleId);
}
