package com.project.lovesecret.common.mail;

import java.util.Objects;

/**
 * One e-mail, ready to send (SPEC §7.4): sent as {@code multipart/alternative} with a plain-text part for clients
 * that show no HTML, and the HTML part for the others.
 *
 * @param to the recipient's address
 * @param subject one line, plain text
 * @param text the plain-text body
 * @param html the HTML body; every value written by users must already be escaped
 */
public record EmailMessage(String to, String subject, String text, String html) {

    public EmailMessage {
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(html, "html");
        if (subject.contains("\n") || subject.contains("\r")) {
            throw new IllegalArgumentException("an e-mail subject is one line");
        }
    }

    /** Leaves out the bodies and the address (personal data, user content) when a message is logged by mistake. */
    @Override
    public String toString() {
        return "EmailMessage[to=" + EmailAddresses.mask(to) + "]";
    }
}
