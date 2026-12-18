package com.project.lovesecret.breakup.api;

import com.project.lovesecret.breakup.service.CoupleEndingService;
import com.project.lovesecret.pairing.api.CoupleEnding;
import org.springframework.stereotype.Component;

/** Lets pairing record a late ENDED; forwards to {@link CoupleEndingService}. */
@Component
class BreakupCoupleEnding implements CoupleEnding {

    private final CoupleEndingService service;

    BreakupCoupleEnding(CoupleEndingService service) {
        this.service = service;
    }

    @Override
    public void endIfOverdue(long userId) {
        service.endIfOverdue(userId);
    }
}
