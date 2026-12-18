package com.project.lovesecret.star.repository;

import com.project.lovesecret.star.entity.StarGift;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StarGiftRepository extends JpaRepository<StarGift, Long> {

    /**
     * BR-SG-5: gifts the caller received in the couple, newest first, strictly after the cursor position (if any).
     * Uses {@code idx_star_gift_couple_receiver_created}.
     */
    @Query("""
            select g from StarGift g
            where g.coupleId = :coupleId and g.receiverId = :userId
              and (:afterCreatedAt is null or g.createdAt < :afterCreatedAt
                   or (g.createdAt = :afterCreatedAt and g.id < :afterId))
            order by g.createdAt desc, g.id desc
            """)
    List<StarGift> findReceived(
            @Param("coupleId") long coupleId,
            @Param("userId") long userId,
            @Param("afterCreatedAt") Instant afterCreatedAt,
            @Param("afterId") long afterId,
            Limit limit);

    /**
     * BR-SG-7: gifts the caller gave in the couple, newest first, strictly after the cursor position (if any).
     * Uses {@code idx_star_gift_couple_giver_created}.
     */
    @Query("""
            select g from StarGift g
            where g.coupleId = :coupleId and g.giverId = :userId
              and (:afterCreatedAt is null or g.createdAt < :afterCreatedAt
                   or (g.createdAt = :afterCreatedAt and g.id < :afterId))
            order by g.createdAt desc, g.id desc
            """)
    List<StarGift> findGiven(
            @Param("coupleId") long coupleId,
            @Param("userId") long userId,
            @Param("afterCreatedAt") Instant afterCreatedAt,
            @Param("afterId") long afterId,
            Limit limit);

    /** One gift the caller gave or received in the couple; anything else reads as missing (SPEC §7.1). */
    @Query("""
            select g from StarGift g
            where g.id = :id and g.coupleId = :coupleId
              and (g.giverId = :userId or g.receiverId = :userId)
            """)
    Optional<StarGift> findVisible(
            @Param("id") long id, @Param("coupleId") long coupleId, @Param("userId") long userId);

    /**
     * BR-BR-5: every row of an ENDED couple. Runs in the ENDED transaction of {@code breakup} (another module): flush,
     * never clear (persistence.md).
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from StarGift x where x.coupleId = :coupleId")
    int deleteByCoupleId(@Param("coupleId") long coupleId);
}
