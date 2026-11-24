package com.project.lovesecret.pairing.dto;

import com.project.lovesecret.pairing.entity.PairRequestStatus;
import java.time.Instant;

/**
 * A pair request as the sender or the receiver sees it. Both see the same fields: the other person
 * by display name only (BR-PR-14).
 *
 * @param status as derived at request time: an overdue PENDING request is EXPIRED (BR-PR-8)
 * @param expiresAt {@code createdAt + pair.request.ttl}
 */
public record PairRequestResponse(
        long id,
        PairRequestDirection direction,
        PersonResponse counterpart,
        PairRequestStatus status,
        Instant createdAt,
        Instant expiresAt) {}
