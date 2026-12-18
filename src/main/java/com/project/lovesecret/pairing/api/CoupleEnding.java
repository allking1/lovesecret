package com.project.lovesecret.pairing.api;

/**
 * Records ENDED for a couple whose PAUSED time ran out before the job did (DATA-MODEL §3.1, "chốt muộn"):
 * implemented by {@code breakup}, which owns the ENDED scenario (archives, deleting the couple's data). Pairing calls
 * it where a stale {@code current_couple_id} would get in the way: before pairing someone again, and when a page asks
 * for the current couple.
 */
public interface CoupleEnding {

    /**
     * If {@code userId}'s couple is PAUSED and past its window, runs the ENDED scenario in its own transaction;
     * otherwise does nothing. Idempotent. Must be called <b>outside</b> any transaction: the scenario takes the couple
     * row and then the users rows, so it must never run inside a transaction that already holds locks.
     *
     * @throws org.springframework.transaction.IllegalTransactionStateException inside a transaction
     */
    void endIfOverdue(long userId);
}
