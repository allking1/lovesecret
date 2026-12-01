package com.project.lovesecret.pairing.repository;

import com.project.lovesecret.pairing.entity.Couple;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CoupleRepository extends JpaRepository<Couple, Long> {

    /**
     * Share-locks the couple row ({@code FOR SHARE}) until the transaction ends: the write fence of
     * SPEC §7.2. A locking read always returns the latest committed row, even under REPEATABLE READ.
     * Returns a projection, not the entity: an entity already in the persistence context would come back
     * as the old object in memory, not the row just read under the lock.
     */
    @Query(
            value = "SELECT user1_id AS user1Id, user2_id AS user2Id, status AS status FROM couple"
                    + " WHERE id = :id FOR SHARE",
            nativeQuery = true)
    Optional<LockedCouple> lockForShare(long id);

    /** The couple row as read under {@link #lockForShare}. */
    interface LockedCouple {
        long getUser1Id();

        long getUser2Id();

        String getStatus();
    }
}
