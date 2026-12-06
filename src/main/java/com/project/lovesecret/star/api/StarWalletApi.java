package com.project.lovesecret.star.api;

/** What other modules may do with a wallet: spend its stars (BR-SC-6/7, opening a Secret). */
public interface StarWalletApi {

    /**
     * Takes {@code amount} stars from the balance of {@code userId} in {@code coupleId}, or nothing when there are
     * fewer. {@code totalReceived} never changes (BR-SC-7). Locks the wallet row until the caller's transaction
     * ends, so two spends of the same wallet queue and the balance never goes below 0 (SPEC §7.2). Lock order: after
     * the couple row and the caller's own rows (e.g. the Secret), like every write of couple data. Leaves the
     * caller's persistence context as it is, so entities the caller loaded stay managed and their later changes are
     * written.
     *
     * @throws org.springframework.transaction.IllegalTransactionStateException outside a transaction
     */
    SpendOutcome spend(long coupleId, long userId, int amount);
}
