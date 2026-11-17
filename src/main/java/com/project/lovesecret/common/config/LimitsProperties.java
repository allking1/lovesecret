package com.project.lovesecret.common.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Text-length and count limits (SPEC §6, keys {@code limits.*}). Lengths are NFC code points. */
@Validated
@ConfigurationProperties(prefix = "limits")
public record LimitsProperties(
        @Positive int email,
        @NotNull @Valid Range password,
        @Positive int displayName,
        @Positive int eventName,
        @Positive int eventsPerUser,
        @Positive int diaryContent,
        @Positive int starMessage,
        @Positive int secretTitle,
        @Positive int secretContent,
        @Positive int secretMaxPrice,
        @Positive int pageSize) {

    /** Inclusive length range. */
    public record Range(@Positive int min, @Positive int max) {

        @AssertTrue(message = "min must not exceed max")
        public boolean isOrdered() {
            return min <= max;
        }
    }
}
