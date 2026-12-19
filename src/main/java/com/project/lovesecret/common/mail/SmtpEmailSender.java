package com.project.lovesecret.common.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

/**
 * Sends through the SMTP server of {@code spring.mail.*}: Gmail on port 587 with STARTTLS, logged in with an App
 * Password (SPEC §7.4). One connection per message: the volume is a few reminders a day.
 *
 * <p>The message is {@code multipart/related} around a {@code multipart/alternative} (plain text + HTML), all in
 * UTF-8, so Vietnamese survives every client and inline images can be added to the HTML part.
 */
public class SmtpEmailSender implements EmailSender {

    private final JavaMailSender mailSender;
    private final InternetAddress from;

    /**
     * @param fromAddress must be the Gmail account that logs in: Gmail rewrites or refuses any other sender
     */
    public SmtpEmailSender(JavaMailSender mailSender, String fromAddress, String fromName) {
        this.mailSender = mailSender;
        try {
            this.from = new InternetAddress(fromAddress, fromName, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException impossible) {
            throw new IllegalStateException("UTF-8 is always supported", impossible);
        }
    }

    @Override
    public void send(EmailMessage message) {
        try {
            MimeMessage mime = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(
                    mime, MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(message.to());
            helper.setSubject(message.subject());
            helper.setText(message.text(), message.html());
            for (InlineImage image : message.images()) {
                helper.addInline(image.contentId(), image.source(), image.contentType());
            }
            mailSender.send(mime);
        } catch (MessagingException | MailException e) {
            throw new EmailDeliveryException("The SMTP server did not accept the e-mail", e);
        }
    }
}
