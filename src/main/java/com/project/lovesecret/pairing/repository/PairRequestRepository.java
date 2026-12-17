package com.project.lovesecret.pairing.repository;

import com.project.lovesecret.pairing.entity.PairRequest;
import com.project.lovesecret.pairing.entity.PairRequestStatus;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Pair requests. Every {@code cutoff} is {@code now - pair.request.ttl}: a request is still alive while
 * {@code created_at > cutoff} (BR-PR-8). Changes made by people require that; the expiry job requires
 * {@code created_at <= cutoff}. The two conditions exclude each other, so a request accepted exactly
 * when it expires has one outcome only (SPEC §7.2, DATA-MODEL §3.2).
 *
 * <p>Enum literals such as {@code PENDING} are unqualified: Hibernate infers their type from the
 * {@code status} attribute they are compared with.
 */
public interface PairRequestRepository extends JpaRepository<PairRequest, Long> {

    /** BR-PR-2: a live request sent by {@code senderId}. */
    @Query("""
            select count(r) > 0 from PairRequest r
            where r.senderId = :senderId and r.status = PENDING and r.createdAt > :cutoff
            """)
    boolean existsLiveSentBy(@Param("senderId") long senderId, @Param("cutoff") Instant cutoff);

    /** BR-PR-3: a live request sent to {@code receiverId}. */
    @Query("""
            select count(r) > 0 from PairRequest r
            where r.receiverId = :receiverId and r.status = PENDING and r.createdAt > :cutoff
            """)
    boolean existsLiveReceivedBy(@Param("receiverId") long receiverId, @Param("cutoff") Instant cutoff);

    /** BR-PR-12: {@code receiverId} declined a request of {@code senderId} after {@code since}. */
    @Query("""
            select count(r) > 0 from PairRequest r
            where r.senderId = :senderId and r.receiverId = :receiverId
              and r.status = DECLINED and r.resolvedAt > :since
            """)
    boolean existsDeclinedSince(
            @Param("senderId") long senderId, @Param("receiverId") long receiverId, @Param("since") Instant since);

    /**
     * PENDING → {@code status} if still live. Used for accept, decline, cancel and the BR-PR-10
     * auto-cancel.
     *
     * @return 0 when the request is no longer PENDING or is overdue
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update PairRequest r set r.status = :status, r.resolvedAt = :now
            where r.id = :id and r.status = PENDING and r.createdAt > :cutoff
            """)
    int resolve(
            @Param("id") long id,
            @Param("status") PairRequestStatus status,
            @Param("now") Instant now,
            @Param("cutoff") Instant cutoff);

    /**
     * BR-PR-15: the stored status as of now. A scalar query reads the row itself, never the copy the
     * persistence context may still hold from before a concurrent change.
     */
    @Query("select r.status from PairRequest r where r.id = :id")
    PairRequestStatus findStatusById(@Param("id") long id);

    /**
     * "Decline all" (BR-PR-3): every live request to {@code receiverId}, ascending id. The caller declines them one
     * by one with {@link #resolve}, in this order (like {@link #findOtherLiveOf}), and notifies the sender of each
     * one its update won: a request cancelled in between is then never told "declined".
     */
    @Query("""
            select new com.project.lovesecret.pairing.repository.PairRequestParties(r.id, r.senderId, r.receiverId)
            from PairRequest r
            where r.receiverId = :receiverId and r.status = PENDING and r.createdAt > :cutoff
            order by r.id
            """)
    List<PairRequestParties> findLiveReceivedBy(@Param("receiverId") long receiverId, @Param("cutoff") Instant cutoff);

    /**
     * BR-PR-10: the other live requests of either person (sent or received), ascending id. The caller
     * cancels them one by one in this order: two acceptances that share such requests then lock them in
     * the same order and cannot deadlock. Complete because the caller holds both users' row locks, and
     * sending a request needs them too.
     */
    @Query("""
            select new com.project.lovesecret.pairing.repository.PairRequestParties(r.id, r.senderId, r.receiverId)
            from PairRequest r
            where r.status = PENDING and r.createdAt > :cutoff and r.id <> :exceptId
              and (r.senderId in (:userA, :userB) or r.receiverId in (:userA, :userB))
            order by r.id
            """)
    List<PairRequestParties> findOtherLiveOf(
            @Param("userA") long userA,
            @Param("userB") long userB,
            @Param("exceptId") long exceptId,
            @Param("cutoff") Instant cutoff);

    /** Live requests received, newest first, strictly after the cursor position (if any). */
    @Query("""
            select r from PairRequest r
            where r.receiverId = :userId and r.status = PENDING and r.createdAt > :cutoff
              and (:afterCreatedAt is null or r.createdAt < :afterCreatedAt
                   or (r.createdAt = :afterCreatedAt and r.id < :afterId))
            order by r.createdAt desc, r.id desc
            """)
    List<PairRequest> findLiveReceived(
            @Param("userId") long userId,
            @Param("cutoff") Instant cutoff,
            @Param("afterCreatedAt") Instant afterCreatedAt,
            @Param("afterId") long afterId,
            Limit limit);

    /** Live requests sent, newest first, strictly after the cursor position (if any). */
    @Query("""
            select r from PairRequest r
            where r.senderId = :userId and r.status = PENDING and r.createdAt > :cutoff
              and (:afterCreatedAt is null or r.createdAt < :afterCreatedAt
                   or (r.createdAt = :afterCreatedAt and r.id < :afterId))
            order by r.createdAt desc, r.id desc
            """)
    List<PairRequest> findLiveSent(
            @Param("userId") long userId,
            @Param("cutoff") Instant cutoff,
            @Param("afterCreatedAt") Instant afterCreatedAt,
            @Param("afterId") long afterId,
            Limit limit);

    /** Expiry job: overdue requests still recorded as PENDING, oldest first. */
    @Query("""
            select new com.project.lovesecret.pairing.repository.PairRequestParties(r.id, r.senderId, r.receiverId)
            from PairRequest r
            where r.status = PENDING and r.createdAt <= :cutoff
            order by r.createdAt, r.id
            """)
    List<PairRequestParties> findOverduePending(@Param("cutoff") Instant cutoff, Limit limit);

    /** Expiry job: records EXPIRED only if still PENDING and overdue (BR-PR-8). Idempotent. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update PairRequest r set r.status = EXPIRED, r.resolvedAt = :now
            where r.id = :id and r.status = PENDING and r.createdAt <= :cutoff
            """)
    int expire(@Param("id") long id, @Param("now") Instant now, @Param("cutoff") Instant cutoff);
}
