package com.project.lovesecret.pairing.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.pairing.api.CoupleView;
import com.project.lovesecret.pairing.dto.CoupleResponse;
import com.project.lovesecret.pairing.dto.PersonResponse;
import com.project.lovesecret.pairing.entity.Couple;
import com.project.lovesecret.pairing.repository.CoupleRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The caller's couple ({@code GET /api/couples/current}). */
@Service
public class CoupleService {

    private final CoupleAccessService access;
    private final CoupleRepository couples;
    private final UserApi users;
    private final Clock clock;

    public CoupleService(CoupleAccessService access, CoupleRepository couples, UserApi users, Clock clock) {
        this.access = access;
        this.couples = couples;
        this.users = users;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CoupleResponse current(long userId) {
        Instant now = DatabaseTime.now(clock);
        CoupleView context = access.read(userId, now);
        Couple couple =
                couples.findById(context.coupleId()).orElseThrow(() -> new BusinessException(ErrorCode.NOT_IN_COUPLE));
        return toResponse(couple, userId, now);
    }

    /** The couple seen by {@code viewerId}; also used inside the accepting transaction. */
    public CoupleResponse toResponse(Couple couple, long viewerId, Instant now) {
        long partnerId = couple.partnerOf(viewerId);
        String partnerName = users.displayNames(List.of(partnerId)).get(partnerId);
        LocalDate today = LocalDate.ofInstant(now, clock.getZone());
        return new CoupleResponse(
                couple.getId(),
                new PersonResponse(partnerName),
                couple.getStatus(),
                couple.startedOn(clock.getZone()),
                couple.dayNumber(today, clock.getZone()));
    }
}
