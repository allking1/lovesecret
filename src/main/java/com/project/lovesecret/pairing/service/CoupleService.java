package com.project.lovesecret.pairing.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.pairing.api.CoupleEnding;
import com.project.lovesecret.pairing.api.CoupleView;
import com.project.lovesecret.pairing.api.PauseWindow;
import com.project.lovesecret.pairing.dto.CoupleResponse;
import com.project.lovesecret.pairing.dto.PauseResponse;
import com.project.lovesecret.pairing.dto.PersonResponse;
import com.project.lovesecret.pairing.entity.Couple;
import com.project.lovesecret.pairing.entity.CoupleStatus;
import com.project.lovesecret.pairing.repository.CoupleRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The caller's couple ({@code GET /api/couples/current}). */
@Service
public class CoupleService {

    private static final Logger log = LoggerFactory.getLogger(CoupleService.class);

    private final CoupleAccessService access;
    private final CoupleRepository couples;
    private final UserApi users;
    private final CoupleEnding ending;
    private final PauseWindow window;
    private final TransactionTemplate readOnly;
    private final Clock clock;

    public CoupleService(
            CoupleAccessService access,
            CoupleRepository couples,
            UserApi users,
            CoupleEnding ending,
            PauseWindow window,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.access = access;
        this.couples = couples;
        this.users = users;
        this.ending = ending;
        this.window = window;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
        this.clock = clock;
    }

    /**
     * Every page asks for the couple when it loads and when it refreshes, so a couple whose PAUSED time ran out is
     * recorded as ENDED here first, outside any transaction (DATA-MODEL §3.1): the archive and the notifications
     * exist the moment the person sees they are no longer paired, whenever the job runs.
     */
    public CoupleResponse current(long userId) {
        endIfOverdue(userId);
        return readOnly.execute(status -> read(userId));
    }

    /**
     * A lock problem while recording ENDED only delays the recording (the job or the next page does it): the answer
     * below derives ENDED anyway, so the page still shows the right state instead of an error.
     */
    private void endIfOverdue(long userId) {
        try {
            ending.endIfOverdue(userId);
        } catch (TransientDataAccessException lockProblem) {
            log.warn("Could not record ENDED for the couple of user {} now: {}", userId, lockProblem.toString());
        }
    }

    private CoupleResponse read(long userId) {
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
                couple.dayNumber(today, clock.getZone()),
                pause(couple, viewerId, now));
    }

    /** BR-BR-1/3: who pressed "Chia tay" and how long is left, by the server's clock. */
    private PauseResponse pause(Couple couple, long viewerId, Instant now) {
        if (couple.getStatus() != CoupleStatus.PAUSED) {
            return null;
        }
        Instant restoreUntil = window.restoreUntil(couple.getPausedAt());
        long remainingMs = Math.max(0, Duration.between(now, restoreUntil).toMillis());
        return new PauseResponse(
                Long.valueOf(viewerId).equals(couple.getPausedById()), couple.getPausedAt(), restoreUntil, remainingMs);
    }
}
