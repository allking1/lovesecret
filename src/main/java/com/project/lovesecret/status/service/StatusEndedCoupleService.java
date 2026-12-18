package com.project.lovesecret.status.service;

import com.project.lovesecret.status.repository.StatusRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What Status gives to the ENDED scenario: nothing is archived; both lines are deleted (BR-BR-5).
 * Runs inside the ENDED transaction ({@code MANDATORY}), which holds the couple row's exclusive lock: nothing of the
 * couple changes meanwhile (DATA-MODEL §6).
 */
@Service
public class StatusEndedCoupleService {

    private final StatusRepository statuses;

    public StatusEndedCoupleService(StatusRepository statuses) {
        this.statuses = statuses;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteCoupleData(long coupleId) {
        statuses.deleteByCoupleId(coupleId);
    }
}
