package com.project.lovesecret.common.validation;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** A missing or non-positive text limit stops the app at startup, not at the first request. */
class TextLimitsVerifierTest {

    private static MockEnvironment allLimits() {
        MockEnvironment environment = new MockEnvironment();
        for (TextLimit limit : TextLimit.values()) {
            environment.setProperty(limit.propertyKey(), "10");
        }
        return environment;
    }

    @Test
    void allLimitsPresent_passes() {
        assertThatCode(() -> new TextLimitsVerifier(allLimits()).afterPropertiesSet())
                .doesNotThrowAnyException();
    }

    @Test
    void missingLimit_failsStartup() {
        MockEnvironment environment = new MockEnvironment();
        assertThatThrownBy(() -> new TextLimitsVerifier(environment).afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("limits.email");
    }

    @Test
    void zeroLimit_failsStartup() {
        MockEnvironment environment = allLimits().withProperty("status.max-length", "0");
        assertThatThrownBy(() -> new TextLimitsVerifier(environment).afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("status.max-length");
    }
}
