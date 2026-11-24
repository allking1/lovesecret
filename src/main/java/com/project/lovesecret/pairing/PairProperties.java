package com.project.lovesecret.pairing;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Pair request settings (SPEC BR-PR-6, BR-PR-8, BR-PR-12). {@code pair.code-change-daily-limit} is
 * bound by {@code auth.PairCodeProperties}: pair codes belong to the account.
 */
@Validated
@ConfigurationProperties(prefix = "pair")
public record PairProperties(@NotNull @Valid Request request) {

    /**
     * @param ttl a PENDING request is EXPIRED once {@code createdAt + ttl <= now} (BR-PR-8)
     * @param dailyLimit sends per user per calendar day, failed ones included (BR-PR-6)
     * @param resendCooldown no new request to someone who declined you for this long (BR-PR-12)
     * @param expiryCheckInterval pause between two runs of the job that records EXPIRED (§7.3)
     */
    public record Request(
            @NotNull @DurationMin(seconds = 1) Duration ttl,
            @Positive int dailyLimit,
            @NotNull @DurationMin(seconds = 1) Duration resendCooldown,
            @NotNull @DurationMin(seconds = 1) Duration expiryCheckInterval) {}
}
