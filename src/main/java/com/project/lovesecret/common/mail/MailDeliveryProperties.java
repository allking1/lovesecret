package com.project.lovesecret.common.mail;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How e-mails leave the app (SPEC §7.4). Technical settings, not business numbers. The SMTP server itself is
 * configured by Spring Boot's {@code spring.mail.*}.
 *
 * @param delivery {@code smtp} sends through {@code spring.mail.*}; {@code log} only writes them to the log (dev)
 * @param fromAddress the sender; Gmail only accepts the account that logs in ({@code MAIL_USERNAME})
 * @param fromName the sender's name shown in mail clients
 * @param maxConcurrentSends sender threads, hence SMTP connections open at once
 * @param queueCapacity e-mails waiting for a sender thread; more are dropped (and logged)
 */
@Validated
@ConfigurationProperties(prefix = "app.mail")
public record MailDeliveryProperties(
        @NotNull MailDelivery delivery,
        String fromAddress,
        @NotBlank String fromName,
        @Min(1) int maxConcurrentSends,
        @Min(1) int queueCapacity) {

    /** Where e-mails go. */
    public enum MailDelivery {
        SMTP,
        LOG
    }
}
