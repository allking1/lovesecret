package com.project.lovesecret.common.time;

import com.project.lovesecret.common.config.AppProperties;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The single source of "now". Business code injects {@link Clock} and calls
 * {@code Instant.now(clock)} / {@code LocalDate.now(clock)} instead of the no-arg versions,
 * so tests can move time forward (5-minute diary window, 24h status, 72h pause…).
 *
 * <p>The clock's zone is the business timezone (SPEC §2, {@code app.timezone}), so
 * {@code LocalDate.now(clock)} is "today" in Asia/Ho_Chi_Minh regardless of the server's zone.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean
    Clock clock(AppProperties appProperties) {
        return Clock.system(appProperties.timezone());
    }
}
