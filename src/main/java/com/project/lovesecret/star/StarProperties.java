package com.project.lovesecret.star;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Star gifting settings (SPEC BR-SG-2). */
@Validated
@ConfigurationProperties(prefix = "star")
public record StarProperties(@Positive int dailyLimit) {}
