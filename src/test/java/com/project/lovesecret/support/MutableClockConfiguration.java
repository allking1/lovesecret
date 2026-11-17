package com.project.lovesecret.support;

import com.project.lovesecret.common.config.AppProperties;
import java.time.LocalDateTime;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Replaces the application {@code Clock} with a {@link MutableClock} in the business timezone.
 * Tests inject {@code MutableClock} and call {@code set(...)} / {@code advance(...)}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class MutableClockConfiguration {

    /** Default "now" for tests: 17/11/2026 09:00 in Asia/Ho_Chi_Minh. */
    public static final LocalDateTime DEFAULT_NOW = LocalDateTime.of(2026, 11, 17, 9, 0);

    @Bean
    @Primary
    MutableClock mutableClock(AppProperties appProperties) {
        return new MutableClock(DEFAULT_NOW.atZone(appProperties.timezone()).toInstant(), appProperties.timezone());
    }
}
