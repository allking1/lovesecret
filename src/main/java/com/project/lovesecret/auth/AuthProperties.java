package com.project.lovesecret.auth;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Login lockout settings (SPEC BR-AC-5). */
@Validated
@ConfigurationProperties(prefix = "auth")
public record AuthProperties(
        @Positive int maxFailedLogins, @NotNull Duration lockoutDuration) {}
