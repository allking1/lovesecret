package com.project.lovesecret.pairing.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Breakup, restore and ENDED as changes of the {@code couple} row, which {@code pairing} owns (SPEC 4.2,
 * DATA-MODEL §5). Used by {@code breakup}, which adds the notifications, the archives and the job around them. Each
 * change is one conditional {@code UPDATE}: the condition is the guard against a concurrent change of the same row
 * (SPEC §7.2).
 */
public interface CoupleLifecycleApi {

    /**
     * BR-BR-1: ACTIVE → PAUSED, recording who pressed it and when. Must run inside the caller's transaction.
     *
     * @throws com.project.lovesecret.common.error.BusinessException {@code NOT_IN_COUPLE}; {@code COUPLE_PAUSED}
     *     when already PAUSED (pressed again, or by both at once: the second one, BR-BR-2)
     */
    CoupleSnapshot pause(long userId, Instant now);

    /**
     * BR-BR-3: PAUSED → ACTIVE, only by the person who pressed "Chia tay" and only before the window ends. Restoring
     * an ACTIVE couple changes nothing. A refusal is returned, not thrown, for the caller to word. Must run inside
     * the caller's transaction.
     *
     * @throws com.project.lovesecret.common.error.BusinessException {@code NOT_IN_COUPLE}, also when ENDED
     */
    RestoreOutcome restore(long userId, Instant now);

    /**
     * PAUSED → ENDED when the window is over at {@code now}, and both members are free to pair again (BR-BR-6).
     * Empty when the couple was not PAUSED and over (ended already, or just restored): the caller then does nothing
     * more, which makes the ENDED scenario idempotent (SPEC §7.3). Locks the couple row, then both users rows (lock
     * order {@code couple} → {@code users}). Must run inside the caller's transaction.
     */
    Optional<EndedCouple> markEnded(long coupleId, Instant now);

    /** The id of {@code userId}'s couple if it is PAUSED and over at {@code now}. Plain read. */
    Optional<Long> overdueCoupleOf(long userId, Instant now);

    /** Ids of couples PAUSED and over at {@code now}, above {@code afterId}, ascending, at most {@code limit}. */
    List<Long> overdueCoupleIds(Instant now, long afterId, int limit);
}
