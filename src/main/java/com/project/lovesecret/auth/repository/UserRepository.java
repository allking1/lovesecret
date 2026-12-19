package com.project.lovesecret.auth.repository;

import com.project.lovesecret.auth.entity.User;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByEmail(String email);

    /** {@code SELECT … FOR UPDATE}: use as the first read of a transaction that changes the user. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.email = :email")
    Optional<User> findByEmailForUpdate(@Param("email") String email);

    /** {@code SELECT … FOR UPDATE}: use as the first read of a transaction that changes the user. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") long id);

    /** Read on every authenticated request to drop sessions of an older password (BR-AC-4). */
    @Query("select u.credentialsVersion from User u where u.id = :id")
    Optional<Integer> findCredentialsVersion(@Param("id") long id);

    // ---------------------------------------------------------------- pairing (through auth.api.UserApi)

    /** Plain read: who owns a code. Must be confirmed under the lock ({@link #findPairingRowsForUpdate}). */
    @Query(value = PAIRING_COLUMNS + " WHERE pair_code = :pairCode", nativeQuery = true)
    Optional<PairingRow> findPairingRowByPairCode(@Param("pairCode") String pairCode);

    @Query(value = PAIRING_COLUMNS + " WHERE id = :id", nativeQuery = true)
    Optional<PairingRow> findPairingRowById(@Param("id") long id);

    /**
     * {@code SELECT … FOR UPDATE} of up to two rows in ascending id order, the lock order of every
     * pairing transaction (no deadlock between them). Native and a projection on purpose: a locked
     * read through JPA would hand back an entity already in the persistence context without refreshing
     * it, while this always returns the values read under the lock.
     */
    @Query(value = PAIRING_COLUMNS + " WHERE id IN (:ids) ORDER BY id FOR UPDATE", nativeQuery = true)
    List<PairingRow> findPairingRowsForUpdate(@Param("ids") Collection<Long> ids);

    /**
     * The "at most one couple per person" guard (DATA-MODEL §3.1): must touch every given row; fewer
     * means someone got a couple in between and the caller rolls back.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
                    UPDATE users SET current_couple_id = :coupleId
                    WHERE id IN (:ids) AND current_couple_id IS NULL
                    """, nativeQuery = true)
    int assignCouple(@Param("coupleId") long coupleId, @Param("ids") Collection<Long> ids);

    /**
     * BR-BR-6: the members of an ENDED couple are free again. Runs in the ENDED transaction of {@code breakup}
     * (another module), so it flushes but never clears the persistence context (persistence.md).
     */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE users SET current_couple_id = NULL WHERE current_couple_id = :coupleId", nativeQuery = true)
    int releaseCouple(@Param("coupleId") long coupleId);

    @Query("select u.id as id, u.displayName as displayName from User u where u.id in :ids")
    List<DisplayNameRow> findDisplayNames(@Param("ids") Collection<Long> ids);

    @Query("select u.email as email, u.displayName as displayName from User u where u.id = :id")
    Optional<EmailRecipientRow> findEmailRecipientById(@Param("id") long id);

    String PAIRING_COLUMNS = """
            SELECT id AS id, display_name AS displayName, pair_code AS pairCode,
                   accept_pair_requests AS acceptPairRequests, current_couple_id AS currentCoupleId
            FROM users""";

    /** Atomic bump, used when a stolen remember-me token is detected: ends every session at once. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update User u set u.credentialsVersion = u.credentialsVersion + 1 where u.id = :id")
    int incrementCredentialsVersion(@Param("id") long id);
}
