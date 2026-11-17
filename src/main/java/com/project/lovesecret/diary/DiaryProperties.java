package com.project.lovesecret.diary;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Diary settings (SPEC BR-DI-2). */
@Validated
@ConfigurationProperties(prefix = "diary")
public record DiaryProperties(@NotNull Duration editWindow) {}
