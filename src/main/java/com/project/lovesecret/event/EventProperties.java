package com.project.lovesecret.event;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalTime;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Event milestone and reminder settings (SPEC BR-EV-3, BR-EV-7, BR-EV-9). */
@Validated
@ConfigurationProperties(prefix = "event")
public record EventProperties(
        @NotEmpty List<@NotNull @Positive Integer> reminderDaysBefore,
        @NotNull LocalTime reminderTime,
        @Positive int dayMilestoneStep) {}
