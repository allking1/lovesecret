package com.project.lovesecret.auth;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Pair code settings (SPEC BR-PC-3). Same {@code pair} prefix as {@code pairing.PairProperties}, bound
 * here because the code is part of the account ({@code users.pair_code}) and {@code auth} must not
 * depend on {@code pairing}.
 */
@Validated
@ConfigurationProperties(prefix = "pair")
public record PairCodeProperties(@Positive int codeChangeDailyLimit) {}
