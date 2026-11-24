package com.project.lovesecret.auth.service;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import java.time.Duration;

/** Business errors of the {@code auth} module whose message needs a computed value. */
public final class AuthErrors {

    private static final long SECONDS_PER_MINUTE = 60;

    private AuthErrors() {}

    /** BR-AC-5: "…thử lại sau N phút", rounded up so it never says 0. */
    public static BusinessException loginLocked(Duration remaining) {
        long minutes = Math.max(1, (remaining.toSeconds() + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE);
        return new BusinessException(
                ErrorCode.LOGIN_LOCKED, "Bạn đã nhập sai quá nhiều lần. Hãy thử lại sau " + minutes + " phút.");
    }
}
