package com.project.lovesecret.pairing.api;

/**
 * The caller's couple, as checked by {@link CoupleApi}. Couple features filter every query by
 * {@code coupleId}, so they cannot read another couple's data.
 */
public record CoupleView(long coupleId, long me, long partnerId, CoupleState state) {}
