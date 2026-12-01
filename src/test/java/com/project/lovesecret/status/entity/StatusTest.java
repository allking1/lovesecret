package com.project.lovesecret.status.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** BR-ST-2: the one function that decides whether a Status is still shown. */
class StatusTest {

    private static final Duration TTL = Duration.ofHours(24);
    private static final Duration MICRO = Duration.ofNanos(1_000);
    private static final Instant SET_AT = Instant.parse("2026-12-01T01:30:00.123456Z");

    private final Status status = Status.of(1L, 2L, "Nhớ em", SET_AT);

    @Test
    void BR_ST_2_expiresAtIsSetAtPlusTtl() {
        assertThat(status.expiresAt(TTL)).isEqualTo(SET_AT.plus(TTL));
    }

    @Test
    void BR_ST_2_visibleUntilJustBeforeExpiry() {
        assertThat(status.isVisibleAt(SET_AT, TTL)).isTrue();
        assertThat(status.isVisibleAt(SET_AT.plus(TTL).minus(MICRO), TTL)).isTrue();
    }

    @Test
    void BR_ST_2_goneExactlyAtExpiryAndAfter() {
        assertThat(status.isVisibleAt(SET_AT.plus(TTL), TTL)).isFalse();
        assertThat(status.isVisibleAt(SET_AT.plus(TTL).plus(MICRO), TTL)).isFalse();
    }

    @Test
    void BR_ST_2_visibilityCutoffMatchesIsVisibleAt() {
        Instant now = SET_AT.plus(TTL);

        // The query keeps rows with set_at > cutoff; that must agree with isVisibleAt.
        assertThat(SET_AT.isAfter(Status.visibilityCutoff(now, TTL))).isEqualTo(status.isVisibleAt(now, TTL));
        Instant earlier = now.minus(MICRO);
        assertThat(SET_AT.isAfter(Status.visibilityCutoff(earlier, TTL))).isEqualTo(status.isVisibleAt(earlier, TTL));
    }
}
