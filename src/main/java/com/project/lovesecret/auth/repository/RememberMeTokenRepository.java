package com.project.lovesecret.auth.repository;

import com.project.lovesecret.auth.entity.RememberMeToken;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RememberMeTokenRepository extends JpaRepository<RememberMeToken, Long> {

    Optional<RememberMeToken> findBySeries(String series);

    /**
     * Replaces the token only if it is still the presented one and not expired. An UPDATE always
     * reads the latest committed row and locks it, so of two tabs presenting the same token exactly
     * one gets 1 row; the other waits, re-evaluates the condition and gets 0.
     *
     * <p>Keep {@code previousTokenHash} first: MySQL applies SET assignments left to right, each
     * seeing the values already assigned, so it must copy the old hash before it is replaced.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update RememberMeToken t
               set t.previousTokenHash = t.tokenHash,
                   t.tokenHash = :newHash,
                   t.rotatedAt = :now,
                   t.expiresAt = :expiresAt
             where t.series = :series
               and t.tokenHash = :presentedHash
               and t.expiresAt > :now
            """)
    int rotate(
            @Param("series") String series,
            @Param("presentedHash") String presentedHash,
            @Param("newHash") String newHash,
            @Param("now") Instant now,
            @Param("expiresAt") Instant expiresAt);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from RememberMeToken t where t.series = :series")
    int deleteBySeries(@Param("series") String series);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from RememberMeToken t where t.userId = :userId")
    int deleteAllOfUser(@Param("userId") long userId);

    /** Every browser of the user except the one making the request (password change, BR-AC-4). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from RememberMeToken t where t.userId = :userId and t.series <> :keepSeries")
    int deleteAllOfUserExcept(@Param("userId") long userId, @Param("keepSeries") String keepSeries);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from RememberMeToken t where t.userId = :userId and t.expiresAt <= :now")
    int deleteExpiredOfUser(@Param("userId") long userId, @Param("now") Instant now);
}
