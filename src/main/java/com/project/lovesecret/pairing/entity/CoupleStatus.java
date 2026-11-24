package com.project.lovesecret.pairing.entity;

/** Lifecycle of a {@link Couple} (SPEC §4.2); values match {@code ck_couple_status}. */
public enum CoupleStatus {
    ACTIVE,
    PAUSED,
    ENDED
}
