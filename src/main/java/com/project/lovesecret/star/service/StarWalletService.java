package com.project.lovesecret.star.service;

import com.project.lovesecret.star.api.SpendOutcome;
import com.project.lovesecret.star.repository.StarWalletRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Spending stars (BR-SC-6/7), for other modules through {@code StarWalletApi}. Gifts only ever add stars
 * (BR-SG-4); this is the one place that takes them.
 */
@Service
public class StarWalletService {

    private final StarWalletRepository wallets;

    public StarWalletService(StarWalletRepository wallets) {
        this.wallets = wallets;
    }

    /**
     * Locks the wallet row ({@code FOR UPDATE}), decides with the balance read under that lock, then takes the
     * stars with a conditional {@code UPDATE}. Reading under the lock gives the exact balance for the refusal
     * message; the {@code WHERE balance >= amount} of the update and {@code CHECK (balance >= 0)} stay as the last
     * fences. A person without a wallet row has 0 stars (BR-SG-3), and there is no row to lock: nothing can be
     * taken from it, and a gift creating the row meanwhile only adds.
     *
     * <p>MANDATORY: the lock and the spend must belong to the caller's transaction, so the stars are taken only if
     * what they buy (opening the Secret) commits too.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public SpendOutcome spend(long coupleId, long userId, int amount) {
        int balance = wallets.findBalanceForUpdate(coupleId, userId).orElse(0);
        if (balance < amount) {
            return new SpendOutcome.NotEnough(balance);
        }
        if (wallets.debit(coupleId, userId, amount) != 1) {
            throw new IllegalStateException("Wallet changed although its row was locked");
        }
        return new SpendOutcome.Spent(balance - amount);
    }
}
