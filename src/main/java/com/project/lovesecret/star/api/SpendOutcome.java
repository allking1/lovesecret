package com.project.lovesecret.star.api;

/** What {@link StarWalletApi#spend} did: took the stars, or found too few and took nothing. */
public sealed interface SpendOutcome {

    /** The stars were taken. */
    record Spent(int balanceAfter) implements SpendOutcome {}

    /**
     * Fewer stars than asked, read under the wallet's row lock, so the number is exact for the message (BR-SC-6).
     *
     * @param balance the stars the person has (0 when they never received any)
     */
    record NotEnough(int balance) implements SpendOutcome {}
}
