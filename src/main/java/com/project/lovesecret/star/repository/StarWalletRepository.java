package com.project.lovesecret.star.repository;

import com.project.lovesecret.star.entity.StarWallet;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StarWalletRepository extends JpaRepository<StarWallet, Long> {

    /**
     * BR-SG-3: adds {@code amount} to both {@code balance} and {@code total_received}, creating the wallet on the
     * first gift. One atomic statement: it takes the row's write lock (or inserts it), so two gifts at once queue
     * up and neither addition is lost; "find, add in Java, save" would let both read the same balance.
     * {@code AS new} is MySQL 8.0.19+ syntax replacing the deprecated {@code VALUES()}; the old values must be
     * qualified with the table name, since {@code new} has the same column names.
     *
     * @return 1 when the wallet was created, 2 when an existing one was credited (MySQL's count for an upsert)
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
                    INSERT INTO star_wallet (couple_id, user_id, balance, total_received)
                    VALUES (:coupleId, :userId, :amount, :amount) AS new
                    ON DUPLICATE KEY UPDATE balance = star_wallet.balance + new.balance,
                                            total_received = star_wallet.total_received + new.total_received
                    """, nativeQuery = true)
    int credit(long coupleId, long userId, int amount);

    /** BR-SG-7: the caller's own wallet in their current couple; empty = never received a star (0). */
    Optional<StarWallet> findByCoupleIdAndUserId(long coupleId, long userId);

    /**
     * BR-SC-6: the balance, with the wallet row locked ({@code FOR UPDATE}) until the transaction ends, so it is the
     * balance {@link #debit} changes. Empty when the person has no wallet yet (0 stars). Read as a number, not as a
     * {@link StarWallet}, so no entity of this transaction can go stale after {@link #debit}. Uses
     * {@code uk_star_wallet_couple_user}.
     */
    @Query(value = """
                    SELECT balance FROM star_wallet WHERE couple_id = :coupleId AND user_id = :userId FOR UPDATE
                    """, nativeQuery = true)
    Optional<Integer> findBalanceForUpdate(@Param("coupleId") long coupleId, @Param("userId") long userId);

    /**
     * BR-SC-7: takes {@code amount} stars from the balance, never below 0; {@code total_received} is unchanged.
     *
     * <p>Unlike the other modifying queries, this one does not clear the persistence context: it runs inside another
     * module's transaction (opening a Secret, through {@code StarWalletApi}), and clearing would detach that module's
     * entities, so their changes made afterwards (the Secret becoming OPENED) would never be written. Nothing is
     * left stale: the spend reads the balance as a number ({@link #findBalanceForUpdate}), never as an entity.
     *
     * @return 1 when taken, 0 when the wallet has fewer stars or no row
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
                    UPDATE star_wallet SET balance = balance - :amount
                    WHERE couple_id = :coupleId AND user_id = :userId AND balance >= :amount
                    """, nativeQuery = true)
    int debit(@Param("coupleId") long coupleId, @Param("userId") long userId, @Param("amount") int amount);

    /**
     * BR-BR-5: every row of an ENDED couple. Runs in the ENDED transaction of {@code breakup} (another module): flush,
     * never clear (persistence.md).
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from StarWallet x where x.coupleId = :coupleId")
    int deleteByCoupleId(@Param("coupleId") long coupleId);
}
