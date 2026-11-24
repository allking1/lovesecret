package com.project.lovesecret.pairing.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** SPEC BR-PR-8: the derived status of a request around its 72-hour deadline (no Spring). */
class PairRequestTest {

    private static final Duration TTL = Duration.ofHours(72);
    private static final Instant SENT = Instant.parse("2026-11-17T02:00:00Z");
    private static final Duration MICRO = Duration.ofNanos(1_000);

    private final PairRequest request = PairRequest.send(1, 2, SENT);

    @Test
    void BR_PR_8_pendingUntilOneMicrosecondBeforeTheDeadline() {
        assertThat(request.effectiveStatus(SENT.plus(TTL).minus(MICRO), TTL)).isEqualTo(PairRequestStatus.PENDING);
    }

    @Test
    void BR_PR_8_expiredExactlyAtTheDeadline() {
        assertThat(request.effectiveStatus(SENT.plus(TTL), TTL)).isEqualTo(PairRequestStatus.EXPIRED);
        assertThat(request.expiresAt(TTL)).isEqualTo(SENT.plus(TTL));
    }

    @Test
    void BR_PR_8_expiredAfterTheDeadline() {
        assertThat(request.effectiveStatus(SENT.plus(TTL).plus(MICRO), TTL)).isEqualTo(PairRequestStatus.EXPIRED);
    }

    /** BR-PR-15: a status read after loading still turns into EXPIRED only while PENDING and overdue. */
    @Test
    void BR_PR_15_effectiveStatusOfALaterReadStatus() {
        Instant before = SENT.plus(TTL).minus(MICRO);
        Instant atDeadline = SENT.plus(TTL);

        assertThat(request.effectiveStatusOf(PairRequestStatus.PENDING, before, TTL))
                .isEqualTo(PairRequestStatus.PENDING);
        assertThat(request.effectiveStatusOf(PairRequestStatus.PENDING, atDeadline, TTL))
                .isEqualTo(PairRequestStatus.EXPIRED);
        assertThat(request.effectiveStatusOf(PairRequestStatus.CANCELLED, atDeadline, TTL))
                .isEqualTo(PairRequestStatus.CANCELLED);
        assertThat(request.effectiveStatusOf(PairRequestStatus.DECLINED, before, TTL))
                .isEqualTo(PairRequestStatus.DECLINED);
    }

    @Test
    void counterpartOf_seenFromEitherSide() {
        assertThat(request.counterpartOf(1)).isEqualTo(2);
        assertThat(request.counterpartOf(2)).isEqualTo(1);
        assertThatThrownBy(() -> request.counterpartOf(3)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void BR_PR_4_cannotSendToYourself() {
        assertThatThrownBy(() -> PairRequest.send(1, 1, SENT)).isInstanceOf(IllegalArgumentException.class);
    }
}
