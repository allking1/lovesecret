package com.project.lovesecret.status.api;

import com.project.lovesecret.breakup.api.EndedCoupleData;
import com.project.lovesecret.status.service.StatusEndedCoupleService;
import org.springframework.stereotype.Component;

/** Lets the ENDED scenario of {@code breakup} archive and delete this module's data; forwards to the service. */
@Component
class StatusEndedCoupleData implements EndedCoupleData {

    private final StatusEndedCoupleService service;

    StatusEndedCoupleData(StatusEndedCoupleService service) {
        this.service = service;
    }

    @Override
    public void deleteCoupleData(long coupleId) {
        service.deleteCoupleData(coupleId);
    }
}
