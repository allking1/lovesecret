package com.project.lovesecret.pairing.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.pairing.api.CoupleSnapshot;
import com.project.lovesecret.pairing.api.CoupleState;
import com.project.lovesecret.pairing.api.EndedCouple;
import com.project.lovesecret.pairing.api.PauseWindow;
import com.project.lovesecret.pairing.api.RestoreOutcome;
import com.project.lovesecret.pairing.entity.CoupleStatus;
import com.project.lovesecret.pairing.repository.CoupleRepository;
import com.project.lovesecret.pairing.repository.CoupleRepository.CoupleDates;
import com.project.lovesecret.pairing.repository.CoupleRepository.LockedCouple;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Breakup, restore and ENDED on the couple row (SPEC 4.2, DATA-MODEL §5), published through
 * {@code pairing.api.CoupleLifecycleApi}. Each change is a conditional {@code UPDATE} first; only when it changes
 * nothing is the row read again (a locking read, so the latest committed row) to tell why. Reading before the
 * update would decide on a value another transaction may be changing.
 *
 * <p>The changes are {@link Propagation#MANDATORY}: they belong to the caller's transaction, which also writes the
 * notifications and, for ENDED, the archives.
 */
@Service
public class CoupleLifecycleService {

    private static final int COUPLE_SIZE = 2;

    /** One retry when the row changed between the conditional update and the read that explains it. */
    private static final int ATTEMPTS = 2;

    private final CoupleRepository couples;
    private final UserApi users;
    private final PauseWindow window;

    public CoupleLifecycleService(CoupleRepository couples, UserApi users, PauseWindow window) {
        this.couples = couples;
        this.users = users;
        this.window = window;
    }

    /**
     * BR-BR-1; a second press, or the second of two people pressing at once, gets COUPLE_PAUSED (BR-BR-2). When the
     * update found the couple PAUSED but the row reads ACTIVE right after (restored in between: at READ_COMMITTED the
     * update keeps no lock on a row it did not change), the press is tried once more on the new state.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public CoupleSnapshot pause(long userId, Instant now) {
        long coupleId = currentCoupleId(userId);
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            int changed = couples.pause(coupleId, userId, now);
            LockedCouple row = lockedRow(coupleId, userId, now);
            if (changed == 1) {
                return snapshot(coupleId, userId, row, CoupleState.PAUSED, now, userId);
            }
            if (isEnded(row)) {
                throw new BusinessException(ErrorCode.NOT_IN_COUPLE);
            }
            if (CoupleStatus.PAUSED.name().equals(row.getStatus())) {
                throw new BusinessException(ErrorCode.COUPLE_PAUSED);
            }
        }
        throw new BusinessException(ErrorCode.CONFLICT); // changed under us twice in a row
    }

    /**
     * BR-BR-3. Only the facts; {@code breakup} words the refusals. When the row reads restorable right after an
     * update that changed nothing (the caller pressed "Chia tay" again in another tab in between), it is tried once
     * more on the new state.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public RestoreOutcome restore(long userId, Instant now) {
        long coupleId = currentCoupleId(userId);
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            int changed = couples.restore(coupleId, userId, window.cutoff(now));
            LockedCouple row = lockedRow(coupleId, userId, now);
            CoupleSnapshot active = snapshot(coupleId, userId, row, CoupleState.ACTIVE, null, null);
            if (changed == 1) {
                return new RestoreOutcome.Restored(active);
            }
            if (CoupleStatus.ENDED.name().equals(row.getStatus())) {
                throw new BusinessException(ErrorCode.NOT_IN_COUPLE);
            }
            if (CoupleStatus.ACTIVE.name().equals(row.getStatus())) {
                return new RestoreOutcome.AlreadyActive(active);
            }
            if (row.getPausedById() == null || row.getPausedById() != userId) {
                return new RestoreOutcome.NotInitiator();
            }
            if (row.pastWindow()) {
                return new RestoreOutcome.WindowClosed();
            }
        }
        throw new BusinessException(ErrorCode.CONFLICT); // changed under us twice in a row
    }

    /**
     * Step 1 of the ENDED scenario (DATA-MODEL §6): the conditional update, then both members are freed
     * ({@code current_couple_id = NULL}, BR-BR-6). The update locks the couple row first, the release then locks
     * the two users rows: the lock order {@code couple} → {@code users} of every other operation.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<EndedCouple> markEnded(long coupleId, Instant now) {
        Instant cutoff = window.cutoff(now);
        long pauseMicros = ChronoUnit.MICROS.between(cutoff, now); // the pause duration, from the one window rule
        if (couples.markEnded(coupleId, cutoff, pauseMicros) == 0) {
            return Optional.empty(); // ended already, or restored just before
        }
        CoupleDates dates = couples.findDatesById(coupleId).orElseThrow();
        int released = users.releaseCouple(coupleId);
        if (released != COUPLE_SIZE) {
            throw new IllegalStateException("couple " + coupleId + " released " + released + " users");
        }
        return Optional.of(new EndedCouple(
                coupleId, dates.getUser1Id(), dates.getUser2Id(), dates.getCreatedAt(), dates.getEndedAt()));
    }

    /** For the late recording of ENDED (DATA-MODEL §3.1): the caller's couple, if PAUSED and over. */
    @Transactional(readOnly = true)
    public Optional<Long> overdueCoupleOf(long userId, Instant now) {
        return users.currentCoupleId(userId)
                .flatMap(couples::findById)
                .filter(c -> c.getStatus() == CoupleStatus.PAUSED && window.isOver(c.getPausedAt(), now))
                .map(c -> c.getId());
    }

    @Transactional(readOnly = true)
    public List<Long> overdueCoupleIds(Instant now, long afterId, int limit) {
        return couples.findOverdueIds(window.cutoff(now), afterId, Limit.of(limit));
    }

    private long currentCoupleId(long userId) {
        return users.currentCoupleId(userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_IN_COUPLE));
    }

    /** The row as committed now (locking read); a couple the caller is not in counts as none. */
    private LockedCouple lockedRow(long coupleId, long userId, Instant now) {
        return couples.lockForShare(coupleId, window.cutoff(now))
                .filter(row -> row.hasMember(userId))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_IN_COUPLE));
    }

    /** ENDED, recorded or derived (PAUSED past its window, BR-BR-3). */
    private static boolean isEnded(LockedCouple row) {
        return CoupleStatus.ENDED.name().equals(row.getStatus()) || row.pastWindow();
    }

    private static CoupleSnapshot snapshot(
            long coupleId, long userId, LockedCouple row, CoupleState state, Instant pausedAt, Long pausedById) {
        long partnerId = row.getUser1Id() == userId ? row.getUser2Id() : row.getUser1Id();
        return new CoupleSnapshot(coupleId, userId, partnerId, state, pausedAt, pausedById);
    }
}
