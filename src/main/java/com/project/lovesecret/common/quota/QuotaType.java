package com.project.lovesecret.common.quota;

/** The daily limits counted in {@code daily_quota}; values match {@code ck_daily_quota_type}. */
public enum QuotaType {
    /** BR-PR-6: every send that passed the format and sender checks, failed or not. */
    PAIR_REQUEST,
    /** BR-PC-3: successful code changes only. */
    PAIR_CODE_CHANGE,
    /** BR-SG-2 (slice 7): stars given, successful gifts only. */
    STAR_GIFT
}
