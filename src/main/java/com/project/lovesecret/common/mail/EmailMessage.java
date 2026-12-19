package com.project.lovesecret.common.mail;

import java.util.List;
import java.util.Objects;

/**
 * One e-mail, ready to send (SPEC §7.4): sent as {@code multipart/alternative} with a plain-text part for clients
 * that show no HTML, and the HTML part for the others, plus the pictures that HTML shows.
 *
 * @param to the recipient's address
 * @param subject one line, plain text
 * @param text the plain-text body
 * @param html the HTML body; every value written by users must already be escaped
 * @param images the pictures the HTML shows with {@code cid:}, attached to the message
 */
public record EmailMessage(String to, String subject, String text, String html, List<InlineImage> images) {

    public EmailMessage {
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(html, "html");
        images = List.copyOf(images);
        if (subject.contains("\n") || subject.contains("\r")) {
            throw new IllegalArgumentException("an e-mail subject is one line");
        }
    }

    /** A message without pictures. */
    public EmailMessage(String to, String subject, String text, String html) {
        this(to, subject, text, html, List.of());
    }

    /** Leaves out the bodies and the address (personal data, user content) when a message is logged by mistake. */
    @Override
    public String toString() {
        return "EmailMessage[to=" + EmailAddresses.mask(to) + "]";
    }
}
