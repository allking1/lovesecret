package com.project.lovesecret.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.auth.PairCodeProperties;
import com.project.lovesecret.pairing.PairProperties;
import com.project.lovesecret.star.StarProperties;
import com.project.lovesecret.status.StatusProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

/** A wrong business value stops the application at startup instead of silently misbehaving. */
class ConfigValidationTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties({
        StarProperties.class,
        PairProperties.class,
        PairCodeProperties.class,
        LimitsProperties.class,
        StatusProperties.class
    })
    static class PropertiesConfig {}

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(PropertiesConfig.class)
            .withPropertyValues(
                    "star.daily-limit=10",
                    "pair.code-change-daily-limit=5",
                    "pair.request.ttl=72h",
                    "pair.request.daily-limit=10",
                    "pair.request.resend-cooldown=24h",
                    "pair.request.expiry-check-interval=10m",
                    "status.max-length=60",
                    "status.ttl=24h",
                    "limits.email=254",
                    "limits.password.min=8",
                    "limits.password.max=64",
                    "limits.display-name=50",
                    "limits.event-name=100",
                    "limits.events-per-user=100",
                    "limits.diary-content=5000",
                    "limits.star-message=200",
                    "limits.secret-title=100",
                    "limits.secret-content=10000",
                    "limits.secret-max-price=1000",
                    "limits.page-size=20");

    @Test
    void validValuesStart() {
        runner.run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void nonPositiveLimitFailsStartup() {
        runner.withPropertyValues("star.daily-limit=0")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void missingDurationFailsStartup() {
        runner.withPropertyValues("pair.request.ttl=")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void zeroStatusTtlFailsStartup() {
        runner.withPropertyValues("status.ttl=0s")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void passwordMinAboveMaxFailsStartup() {
        runner.withPropertyValues("limits.password.min=70")
                .run(context -> assertThat(context).hasFailed());
    }
}
