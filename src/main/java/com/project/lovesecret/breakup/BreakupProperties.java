package com.project.lovesecret.breakup;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Breakup settings (SPEC §6).
 *
 * @param pauseDuration how long a couple stays PAUSED, and the person who pressed "Chia tay" may restore it
 *     (BR-BR-3); from {@code pausedAt + pauseDuration} on the couple counts as ENDED
 * @param endCheckInterval how often the job records ENDED for overdue couples (SPEC §7.3); the rules never wait
 *     for it
 */
@Validated
@ConfigurationProperties(prefix = "breakup")
public record BreakupProperties(
        @NotNull @DurationMin(seconds = 1) Duration pauseDuration,
        @NotNull @DurationMin(seconds = 1) Duration endCheckInterval) {}
