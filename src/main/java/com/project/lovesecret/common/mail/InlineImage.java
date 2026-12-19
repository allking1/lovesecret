package com.project.lovesecret.common.mail;

import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.core.io.InputStreamSource;

/**
 * A picture carried inside an e-mail and shown by its HTML part as {@code <img src="cid:contentId">} (SPEC §7.4).
 * E-mail clients block pictures from links and cannot load {@code localhost}, but show attached ones at once.
 *
 * @param contentId the name the HTML uses after {@code cid:}; letters, digits, {@code . - _ @} only
 * @param source where the bytes are read from, once per message sent
 * @param contentType e.g. {@code image/png}
 */
public record InlineImage(String contentId, InputStreamSource source, String contentType) {

    private static final Pattern CONTENT_ID = Pattern.compile("[A-Za-z0-9._@-]+");

    public InlineImage {
        Objects.requireNonNull(contentId, "contentId");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(contentType, "contentType");
        if (!CONTENT_ID.matcher(contentId).matches()) {
            throw new IllegalArgumentException("a Content-ID is letters, digits and . - _ @ only");
        }
    }
}
