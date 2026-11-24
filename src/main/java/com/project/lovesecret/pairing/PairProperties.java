package com.project.lovesecret.pairing;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Pair code and pair request settings (SPEC BR-PC-3, BR-PR-6, BR-PR-8, BR-PR-12). */
@Validated
@ConfigurationProperties(prefix = "pair")
public record PairProperties(
        @Positive int codeChangeDailyLimit, @NotNull @Valid Request request) {

    public record Request(
            @NotNull Duration ttl,
            @Positive int dailyLimit,
            @NotNull Duration resendCooldown) {}
}
