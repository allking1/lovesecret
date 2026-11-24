package com.project.lovesecret.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Login lockout (SPEC BR-AC-5) and "remember me" (BR-AC-6) settings. */
@Validated
@ConfigurationProperties(prefix = "auth")
public record AuthProperties(
        @Positive int maxFailedLogins,
        @NotNull @DurationMin(seconds = 1) Duration lockoutDuration,
        @NotNull @Valid RememberMe rememberMe) {

    /**
     * @param duration how long a remember-me login lives after its last use
     * @param rotationGrace how long the token just replaced is still accepted (two tabs at once)
     */
    public record RememberMe(
            @NotNull @DurationMin(seconds = 1) Duration duration,
            @NotNull @DurationMin(seconds = 1) Duration rotationGrace) {}
}
