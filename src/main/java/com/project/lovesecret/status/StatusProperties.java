package com.project.lovesecret.status;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Status settings (SPEC BR-ST-1, BR-ST-2). */
@Validated
@ConfigurationProperties(prefix = "status")
public record StatusProperties(
        @Positive int maxLength,
        @NotNull @DurationMin(seconds = 1) Duration ttl) {}
