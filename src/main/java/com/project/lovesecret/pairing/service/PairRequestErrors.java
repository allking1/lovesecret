package com.project.lovesecret.pairing.service;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.pairing.entity.PairRequestStatus;

/** Business errors of pair requests whose message depends on the request's state. */
final class PairRequestErrors {

    private PairRequestErrors() {}

    /**
     * BR-PR-15: accept, decline or cancel on a request that is no longer pending says what it is now.
     * Both sides can already read that status (BR-PR-8), so the message reveals nothing new.
     */
    static BusinessException notPending(PairRequestStatus current) {
        String message = switch (current) {
            case ACCEPTED -> "Lời mời này đã được đồng ý.";
            case DECLINED -> "Lời mời này đã bị từ chối.";
            // Cancelled by the sender (BR-PR-7) or because either person paired with someone
            // else (BR-PR-10): one text that never says which, so a new partner stays private.
            case CANCELLED -> "Lời mời này đã bị hủy.";
            case EXPIRED -> "Lời mời này đã hết hạn.";
            // Not reachable while the callers hold their locks; the generic text stays true.
            case PENDING -> ErrorCode.PAIR_REQUEST_NOT_PENDING.message();
        };
        return new BusinessException(ErrorCode.PAIR_REQUEST_NOT_PENDING, message);
    }
}
