package com.project.lovesecret.pairing.service;

import com.project.lovesecret.pairing.dto.PairRequestDirection;
import com.project.lovesecret.pairing.dto.PairRequestResponse;
import com.project.lovesecret.pairing.dto.PersonResponse;
import com.project.lovesecret.pairing.entity.PairRequest;
import com.project.lovesecret.pairing.entity.PairRequestStatus;
import java.time.Duration;

/**
 * Builds {@link PairRequestResponse}s: the other person by display name only (BR-PR-14).
 *
 * @param ttl {@code pair.request.ttl}, for {@code expiresAt}
 */
record PairRequestViews(Duration ttl) {

    PairRequestResponse of(PairRequest request, long viewerId, String counterpartName, PairRequestStatus status) {
        PairRequestDirection direction =
                request.isSentBy(viewerId) ? PairRequestDirection.OUTGOING : PairRequestDirection.INCOMING;
        return new PairRequestResponse(
                request.getId(),
                direction,
                new PersonResponse(counterpartName),
                status,
                request.getCreatedAt(),
                request.expiresAt(ttl));
    }
}
