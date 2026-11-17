package com.project.lovesecret.breakup;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Breakup settings (SPEC BR-BR-3). */
@Validated
@ConfigurationProperties(prefix = "breakup")
public record BreakupProperties(@NotNull Duration pauseDuration) {}
