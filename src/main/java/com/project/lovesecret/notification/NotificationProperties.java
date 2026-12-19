package com.project.lovesecret.notification;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Notification settings (SPEC BR-NT-5). */
@Validated
@ConfigurationProperties(prefix = "notification")
public record NotificationProperties(
        @NotNull @DurationMin(seconds = 1) Duration pollInterval) {}
