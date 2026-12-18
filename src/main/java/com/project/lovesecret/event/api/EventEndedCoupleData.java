package com.project.lovesecret.event.api;

import com.project.lovesecret.breakup.api.EndedCoupleData;
import com.project.lovesecret.event.service.EventEndedCoupleService;
import org.springframework.stereotype.Component;

/** Lets the ENDED scenario of {@code breakup} archive and delete this module's data; forwards to the service. */
@Component
class EventEndedCoupleData implements EndedCoupleData {

    private final EventEndedCoupleService service;

    EventEndedCoupleData(EventEndedCoupleService service) {
        this.service = service;
    }

    @Override
    public void deleteCoupleData(long coupleId) {
        service.deleteCoupleData(coupleId);
    }
}
