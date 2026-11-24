package com.project.lovesecret.pairing.service;

import com.project.lovesecret.pairing.entity.CoupleStatus;
import java.time.Instant;

/**
 * The caller's couple, as checked by {@link CoupleAccessService}. Couple features filter every query
 * by {@code coupleId}, so they cannot read another couple's data.
 */
public record CoupleContext(long coupleId, long me, long partnerId, CoupleStatus status, Instant createdAt) {}
