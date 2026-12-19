package com.project.lovesecret.common.mail;

/**
 * Sends e-mails (SPEC §7.4). Business code only sees this interface, so the provider (Gmail SMTP today) can change
 * without touching it. Which implementation runs is chosen by {@code app.mail.delivery} ({@link MailConfig}).
 *
 * <p>Sending is slow and may fail: callers send after their transaction has committed, off the request or job
 * thread, and a failure must never undo business data.
 */
public interface EmailSender {

    /**
     * Sends one message and returns once the provider has accepted it.
     *
     * @throws EmailDeliveryException when the message could not be handed over (bad credentials, provider down,
     *     timeout…)
     */
    void send(EmailMessage message);
}
