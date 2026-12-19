package com.project.lovesecret.common.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes e-mails to the log instead of sending them ({@code app.mail.delivery=log}, the default of profile
 * {@code dev}, SPEC §7.4), so reminders can be checked without a Gmail account.
 *
 * <p>Exception to the logging rule (no addresses, no user content), decided for slice 11: the body contains an event
 * name, and the address is masked. Only ever active where e-mails are not really sent.
 */
public class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public void send(EmailMessage message) {
        log.info(
                "E-mail not sent (app.mail.delivery=log) to={} subject={}\n{}",
                EmailAddresses.mask(message.to()),
                message.subject(),
                message.text());
    }
}
