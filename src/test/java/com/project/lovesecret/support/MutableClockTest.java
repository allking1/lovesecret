package com.project.lovesecret.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class MutableClockTest {

    private static final ZoneId HCM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Instant START = Instant.parse("2026-11-17T02:00:00Z");

    @Test
    void advanceAndReset() {
        MutableClock clock = new MutableClock(START, HCM);
        clock.advance(Duration.ofMinutes(5));
        assertThat(clock.instant()).isEqualTo(START.plusSeconds(300));
        clock.reset();
        assertThat(clock.instant()).isEqualTo(START);
    }

    @Test
    void withZone_sharesTheSameTime() {
        MutableClock clock = new MutableClock(START, HCM);
        Clock utc = clock.withZone(ZoneOffset.UTC);
        clock.advance(Duration.ofHours(1));
        assertThat(utc.instant()).isEqualTo(clock.instant());
        assertThat(utc.getZone()).isEqualTo(ZoneOffset.UTC);
    }
}
