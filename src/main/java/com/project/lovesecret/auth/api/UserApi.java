package com.project.lovesecret.auth.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The only way other modules read or change {@code users} (DATA-MODEL §3.1). Used by {@code pairing},
 * {@code diary}, {@code event} and {@code notification}.
 *
 * <p>The locking and writing methods must run inside the caller's transaction (they fail otherwise):
 * a row lock only protects a decision while it is held, i.e. until the caller's transaction commits.
 */
public interface UserApi {

    /** The user's current couple id, if any. Plain read. */
    Optional<Long> currentCoupleId(long userId);

    /** Who owns {@code pairCode} (normalized). Plain read: confirm under {@link #lockForPairing}. */
    Optional<PairingProfile> findByPairCode(String pairCode);

    /**
     * Locks the given rows ({@code SELECT … FOR UPDATE}, ascending id: the lock order of every pairing
     * transaction) and returns their values as read under the lock, in id order. Pass one id to lock one
     * row, two to lock both people of a request.
     */
    List<PairingProfile> lockForPairing(long... userIds);

    /**
     * Locks one user's row ({@code SELECT … FOR UPDATE}) until the caller's transaction ends, so that per-person
     * "count, then insert" checks run one at a time (BR-EV-8: at most {@code limits.events-per-user} events).
     * Lock order: after the couple row, like every write of couple data.
     */
    void lockUser(long userId);

    /**
     * Sets {@code current_couple_id} of both users if neither has one.
     *
     * @return rows changed; anything but 2 means one of them got a couple in between
     */
    int assignCouple(long coupleId, long userA, long userB);

    /**
     * Clears {@code current_couple_id} of the members of an ENDED couple, so both may pair again (BR-BR-6). Locks
     * their rows; lock order: after the couple row (DATA-MODEL §3.3). Must run inside the caller's transaction.
     *
     * @return rows changed: 2 for a couple whose members still pointed at it
     */
    int releaseCouple(long coupleId);

    /** Current display names by id; unknown ids are missing from the map. */
    Map<Long, String> displayNames(Collection<Long> userIds);

    /** Address and name to e-mail {@code userId} (SPEC §7.4); empty for an unknown id. Plain read, no lock. */
    Optional<EmailRecipient> emailRecipient(long userId);
}
