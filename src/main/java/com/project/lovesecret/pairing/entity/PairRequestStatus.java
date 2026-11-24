package com.project.lovesecret.pairing.entity;

/** Lifecycle of a {@link PairRequest} (SPEC §4.1); values match {@code ck_pair_request_status}. */
public enum PairRequestStatus {
    PENDING,
    ACCEPTED,
    DECLINED,
    CANCELLED,
    EXPIRED
}
