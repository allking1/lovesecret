package com.project.lovesecret.star.repository;

import com.project.lovesecret.star.entity.StarWallet;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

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
}
