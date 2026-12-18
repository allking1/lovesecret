package com.project.lovesecret.event.service;

import com.project.lovesecret.event.repository.EventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What events give to the ENDED scenario: nothing is archived; every event and its reminders are deleted
 * (BR-BR-5).
 * Runs inside the ENDED transaction ({@code MANDATORY}), which holds the couple row's exclusive lock: nothing of the
 * couple changes meanwhile (DATA-MODEL §6).
 */
@Service
public class EventEndedCoupleService {

    private final EventRepository events;

    public EventEndedCoupleService(EventRepository events) {
        this.events = events;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteCoupleData(long coupleId) {
        events.deleteByCoupleId(coupleId);
    }
}
