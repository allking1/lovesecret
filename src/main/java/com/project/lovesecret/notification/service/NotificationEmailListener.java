package com.project.lovesecret.notification.service;

import com.project.lovesecret.auth.api.EmailRecipient;
import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.common.mail.EmailDeliveryException;
import com.project.lovesecret.common.mail.EmailSender;
import com.project.lovesecret.common.mail.MailConfig;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends the e-mail of an e-mailed notification (BR-NT-2, BR-EV-7) once the transaction that created it has
 * committed (SPEC §7.4, DATA-MODEL §3.5).
 *
 * <ul>
 *   <li>{@link TransactionPhase#AFTER_COMMIT}: a rolled-back reminder sends nothing, and a job run twice sends once,
 *       because only the run that inserted the {@code event_reminder} row notifies (BR-EV-9).
 *   <li>{@link Async} on the mail executor: the job, or the request, goes on at once; SMTP is slow and may hang
 *       until its timeout.
 *   <li>A failed delivery is logged and dropped, never retried: the notification is already in the web app, and
 *       nothing here may undo business data (§7.4). An app stopped between the commit and the send loses that
 *       e-mail, for the same reason accepted.
 * </ul>
 */
@Component
public class NotificationEmailListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationEmailListener.class);

    private final UserApi users;
    private final NotificationEmailComposer composer;
    private final EmailSender sender;

    public NotificationEmailListener(UserApi users, NotificationEmailComposer composer, EmailSender sender) {
        this.users = users;
        this.composer = composer;
        this.sender = sender;
    }

    @Async(MailConfig.EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(NotificationEmailRequested request) {
        Optional<EmailRecipient> recipient = users.emailRecipient(request.userId());
        if (recipient.isEmpty()) {
            log.warn(
                    "No e-mail for notificationId={}: userId={} not found", request.notificationId(), request.userId());
            return;
        }
        try {
            sender.send(composer.compose(recipient.orElseThrow(), request.type(), request.content()));
            log.info("E-mailed notificationId={} to userId={}", request.notificationId(), request.userId());
        } catch (EmailDeliveryException failure) {
            // The cause may quote the server's answer, which can contain the address: details only at debug.
            log.warn(
                    "E-mail of notificationId={} to userId={} failed: {}",
                    request.notificationId(),
                    request.userId(),
                    rootCause(failure).getClass().getSimpleName());
            log.debug("E-mail failure of notificationId={}", request.notificationId(), failure);
        }
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause;
    }
}
