package com.project.lovesecret.star.service;

import com.project.lovesecret.star.repository.StarGiftRepository;
import com.project.lovesecret.star.repository.StarWalletRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What stars give to the ENDED scenario: nothing is archived; gifts and wallets (balance and total) are deleted
 * (BR-BR-5), so a new couple starts with empty wallets (BR-BR-6).
 * Runs inside the ENDED transaction ({@code MANDATORY}), which holds the couple row's exclusive lock: nothing of the
 * couple changes meanwhile (DATA-MODEL §6).
 */
@Service
public class StarEndedCoupleService {

    private final StarGiftRepository gifts;
    private final StarWalletRepository wallets;

    public StarEndedCoupleService(StarGiftRepository gifts, StarWalletRepository wallets) {
        this.gifts = gifts;
        this.wallets = wallets;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteCoupleData(long coupleId) {
        gifts.deleteByCoupleId(coupleId);
        wallets.deleteByCoupleId(coupleId);
    }
}
