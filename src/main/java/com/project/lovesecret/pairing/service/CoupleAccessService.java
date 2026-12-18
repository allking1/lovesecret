package com.project.lovesecret.pairing.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.pairing.api.CoupleState;
import com.project.lovesecret.pairing.api.CoupleView;
import com.project.lovesecret.pairing.api.PauseWindow;
import com.project.lovesecret.pairing.entity.CoupleStatus;
import com.project.lovesecret.pairing.repository.CoupleRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one place that decides "which couple is the caller in, and may they do this" (SPEC 5, CLAUDE.md
 * "Nguyên tắc mở rộng"). Changing the PAUSED rule happens here only. Other modules reach it through
 * {@code pairing.api.CoupleApi}.
 *
 * <p>{@code now} is the operation's single "now": a PAUSED couple past its window ({@link PauseWindow}) counts as
 * ENDED at once (BR-BR-3, SPEC §7.3), so nobody reads, writes or saves its data any more, even before the job runs.
 * These checks only <i>derive</i> ENDED; they never record it. They run inside the caller's transaction, where the
 * ENDED scenario (deleting the couple's data, then locking the users rows) must not run: it would need a second
 * connection and could wait on a lock its own caller holds. Recording happens at entry points outside any
 * transaction instead ({@code CoupleEnding}, DATA-MODEL §3.1).
 */
@Service
public class CoupleAccessService {

    private final UserApi users;
    private final CoupleRepository couples;
    private final PauseWindow window;

    public CoupleAccessService(UserApi users, CoupleRepository couples, PauseWindow window) {
        this.users = users;
        this.couples = couples;
        this.window = window;
    }

    /**
     * Reading couple data: ACTIVE or PAUSED.
     *
     * @throws BusinessException {@code NOT_IN_COUPLE} without an ACTIVE/PAUSED couple, or when its PAUSED time is
     *     over (BR-BR-3)
     */
    @Transactional(readOnly = true)
    public CoupleView read(long userId, Instant now) {
        return users.currentCoupleId(userId)
                .flatMap(couples::findById)
                .filter(c -> c.getStatus() != CoupleStatus.ENDED && c.hasMember(userId))
                .filter(c -> c.getStatus() != CoupleStatus.PAUSED || !window.isOver(c.getPausedAt(), now))
                .map(c -> new CoupleView(c.getId(), userId, c.partnerOf(userId), stateOf(c.getStatus())))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_IN_COUPLE));
    }

    /**
     * Writing couple data (SPEC §7.2 "ghi đúng lúc chia tay"): share-locks the couple row, then requires
     * ACTIVE. The lock is held until the caller's transaction commits, so a breakup (an UPDATE needing an
     * exclusive lock) waits for writes in flight, and a write waiting behind a breakup reads PAUSED.
     * MANDATORY: outside a transaction the lock would be released right after the statement.
     *
     * @throws BusinessException {@code NOT_IN_COUPLE}; {@code COUPLE_PAUSED} while PAUSED (BR-BR-2)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public CoupleView lockForWrite(long userId, Instant now) {
        CoupleView couple = lockCouple(userId, now);
        if (couple.state() == CoupleState.PAUSED) {
            throw new BusinessException(ErrorCode.COUPLE_PAUSED);
        }
        return couple;
    }

    /**
     * Saving or unsaving (BR-BR-2, BR-SV-2): the one write still allowed while PAUSED. Takes the same
     * share lock as {@link #lockForWrite}, so a save queues behind {@code PAUSED → ENDED} like any write
     * (SPEC §7.2 "Lưu đúng lúc PAUSED → ENDED"), but accepts ACTIVE and PAUSED.
     *
     * @throws BusinessException {@code NOT_IN_COUPLE}
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public CoupleView lockForSaving(long userId, Instant now) {
        return lockCouple(userId, now);
    }

    /**
     * Share-locks the caller's couple row and returns it as read under the lock; ENDED, recorded or derived
     * (PAUSED past its window), counts as none. A save waiting behind the ENDED scenario reads ENDED here and is
     * refused (SPEC §7.2 "Lưu đúng lúc PAUSED → ENDED").
     */
    private CoupleView lockCouple(long userId, Instant now) {
        // This plain read comes before the lock, unlike the usual "lock first" rule. That is safe because
        // the couple row is then read with a locking read (always the latest committed row, never the
        // snapshot), as a projection (no stale entity), and the membership check rejects a stale id.
        // It does fix the snapshot under REPEATABLE READ, though: a caller whose later plain reads must see
        // rows committed while it waited for a lock runs at READ_COMMITTED (DATA-MODEL §3.6).
        long coupleId = users.currentCoupleId(userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_IN_COUPLE));
        CoupleRepository.LockedCouple couple = couples.lockForShare(coupleId, window.cutoff(now))
                .filter(c -> c.hasMember(userId) && !c.pastWindow())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_IN_COUPLE));
        CoupleState state = stateOf(CoupleStatus.valueOf(couple.getStatus()));
        long partnerId = couple.getUser1Id() == userId ? couple.getUser2Id() : couple.getUser1Id();
        return new CoupleView(coupleId, userId, partnerId, state);
    }

    private static CoupleState stateOf(CoupleStatus status) {
        return switch (status) {
            case ACTIVE -> CoupleState.ACTIVE;
            case PAUSED -> CoupleState.PAUSED;
            case ENDED -> throw new BusinessException(ErrorCode.NOT_IN_COUPLE);
        };
    }
}
