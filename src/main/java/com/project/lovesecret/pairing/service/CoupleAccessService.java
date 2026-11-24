package com.project.lovesecret.pairing.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.pairing.entity.Couple;
import com.project.lovesecret.pairing.entity.CoupleStatus;
import com.project.lovesecret.pairing.repository.CoupleRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one place that decides "which couple is the caller in, and may they do this" (SPEC 5, CLAUDE.md
 * "Nguyên tắc mở rộng"). Changing the PAUSED rule, or adding the late {@code ENDED} recording of slice 10,
 * happens here only. Published to other modules through {@code pairing.api} when the first one needs it.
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
     * @param now the operation's single "now". Unused while no couple can be PAUSED; slice 10 uses it to
     *     treat a PAUSED couple past {@code pausedAt + pause-duration} as ENDED. Recording that ENDED
     *     must then run in its own transaction <i>before</i> this read-only check (DATA-MODEL §3.1, §3.3).
     * @throws BusinessException {@code NOT_IN_COUPLE} without an ACTIVE/PAUSED couple;
     *     {@code COUPLE_PAUSED} for a write while PAUSED (BR-BR-2)
     */
    @Transactional(readOnly = true)
    public CoupleContext require(long userId, AccessMode mode, Instant now) {
        Couple couple = users.currentCoupleId(userId)
                .flatMap(couples::findById)
                .filter(c -> c.getStatus() != CoupleStatus.ENDED && c.hasMember(userId))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_IN_COUPLE));
        if (mode == AccessMode.WRITE && couple.getStatus() == CoupleStatus.PAUSED) {
            throw new BusinessException(ErrorCode.COUPLE_PAUSED);
        }
        return new CoupleContext(
                couple.getId(), userId, couple.partnerOf(userId), couple.getStatus(), couple.getCreatedAt());
    }
}
