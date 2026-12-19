package com.project.lovesecret.common.time;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.common.config.AppProperties;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** SPEC §2 / BR-EV-6: "today" is computed in Asia/Ho_Chi_Minh. */
class ClockConfigTest {

    private static final ZoneId HCM = ZoneId.of("Asia/Ho_Chi_Minh");

    @Test
    void clockUsesBusinessTimezone() {
        Clock clock = new ClockConfig().clock(new AppProperties(HCM, URI.create("http://localhost:8080")));
        assertThat(clock.getZone()).isEqualTo(HCM);
    }

    @Test
    void todayFollowsHcmNotUtc() {
        // 17:30 UTC on 16/11 is already 00:30 on 17/11 in HCM (UTC+7).
        Instant instant = Instant.parse("2026-11-16T17:30:00Z");
        Clock hcm = Clock.fixed(instant, HCM);
        assertThat(LocalDate.now(hcm)).isEqualTo(LocalDate.of(2026, 11, 17));
    }
}
