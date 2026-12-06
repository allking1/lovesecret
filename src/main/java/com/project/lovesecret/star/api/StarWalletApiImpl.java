package com.project.lovesecret.star.api;

import com.project.lovesecret.star.service.StarWalletService;
import org.springframework.stereotype.Component;

/** Forwards to {@link StarWalletService}, where the transaction rules are declared. */
@Component
class StarWalletApiImpl implements StarWalletApi {

    private final StarWalletService service;

    StarWalletApiImpl(StarWalletService service) {
        this.service = service;
    }

    @Override
    public SpendOutcome spend(long coupleId, long userId, int amount) {
        return service.spend(coupleId, userId, amount);
    }
}
