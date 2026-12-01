package com.project.lovesecret.pairing.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.pairing.api.CoupleState;
import com.project.lovesecret.pairing.api.CoupleView;
import com.project.lovesecret.pairing.entity.CoupleStatus;
import com.project.lovesecret.pairing.repository.CoupleRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one place that decides "which couple is the caller in, and may they do this" (SPEC 5, CLAUDE.md
 * "Nguyên tắc mở rộng"). Changing the PAUSED rule, or adding the late {@code ENDED} recording of slice 10,
 * happens here only. Other modules reach it through {@code pairing.api.CoupleApi}.
 *
 * <p>{@code now} is the operation's single "now". Unused while no couple can be PAUSED; slice 10 uses it
 * to treat a PAUSED couple past {@code pausedAt + pause-duration} as ENDED. Recording that ENDED must then
 * run in its own transaction <i>before</i> these checks (DATA-MODEL §3.1, §3.3).
 */
@Service
public class CoupleAccessService {

    private final UserApi users;
    private final CoupleRepository couples;

    public CoupleAccessService(UserApi users, CoupleRepository couples) {
        this.users = users;
        this.couples = couples;
    }

    /**
     * Reading couple data: ACTIVE or PAUSED.
     *
     * @throws BusinessException {@code NOT_IN_COUPLE} without an ACTIVE/PAUSED couple
     */
    @Transactional(readOnly = true)
    public CoupleView read(long userId, Instant now) {
        return users.currentCoupleId(userId)
                .flatMap(couples::findById)
                .filter(c -> c.getStatus() != CoupleStatus.ENDED && c.hasMember(userId))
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
        // This plain read comes before the lock, unlike the usual "lock first" rule. That is safe because
        // the couple row is then read with a locking read (always the latest committed row, never the
        // snapshot), as a projection (no stale entity), and the membership check rejects a stale id.
        long coupleId = users.currentCoupleId(userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_IN_COUPLE));
        CoupleRepository.LockedCouple couple = couples.lockForShare(coupleId)
                .filter(c -> c.getUser1Id() == userId || c.getUser2Id() == userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_IN_COUPLE));
        CoupleStatus status = CoupleStatus.valueOf(couple.getStatus());
        if (status == CoupleStatus.ENDED) {
            throw new BusinessException(ErrorCode.NOT_IN_COUPLE);
        }
        if (status == CoupleStatus.PAUSED) {
            throw new BusinessException(ErrorCode.COUPLE_PAUSED);
        }
        long partnerId = couple.getUser1Id() == userId ? couple.getUser2Id() : couple.getUser1Id();
        return new CoupleView(coupleId, userId, partnerId, CoupleState.ACTIVE);
    }

    private static CoupleState stateOf(CoupleStatus status) {
        return switch (status) {
            case ACTIVE -> CoupleState.ACTIVE;
            case PAUSED -> CoupleState.PAUSED;
            case ENDED -> throw new BusinessException(ErrorCode.NOT_IN_COUPLE);
        };
    }
}
