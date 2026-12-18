package com.project.lovesecret.star.api;

import com.project.lovesecret.breakup.api.EndedCoupleData;
import com.project.lovesecret.star.service.StarEndedCoupleService;
import org.springframework.stereotype.Component;

/** Lets the ENDED scenario of {@code breakup} archive and delete this module's data; forwards to the service. */
@Component
class StarEndedCoupleData implements EndedCoupleData {

    private final StarEndedCoupleService service;

    StarEndedCoupleData(StarEndedCoupleService service) {
        this.service = service;
    }

    @Override
    public void deleteCoupleData(long coupleId) {
        service.deleteCoupleData(coupleId);
    }
}
