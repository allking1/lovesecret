package com.project.lovesecret.common.config;

import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Application-wide settings: {@code app.timezone} (SPEC §6) and {@code app.public-url}, the address people open the
 * app at, used for links in e-mails (SPEC §7.4).
 */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @NotNull ZoneId timezone, @NotNull URI publicUrl) {}
