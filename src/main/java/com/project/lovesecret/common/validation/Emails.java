package com.project.lovesecret.common.validation;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The one definition of an e-mail address (SPEC BR-AC-3): surrounding whitespace removed and lower
 * case before storing or comparing, then a plain ASCII {@code local@domain.tld} shape. ASCII only
 * because event reminders go through Gmail SMTP without SMTPUTF8.
 */
public final class Emails {

    /** RFC 5321 limit of the part before {@code @}. */
    static final int MAX_LOCAL_PART = 64;

    private static final String ATOM = "[a-z0-9!#$%&'*+/=?^_`{|}~-]+";
    private static final String LABEL = "[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?";
    private static final Pattern SHAPE =
            Pattern.compile("^(" + ATOM + "(?:\\." + ATOM + ")*)@(?:" + LABEL + "\\.)+[a-z]{2,63}$");

    private Emails() {}

    /** Trimmed (same whitespace set as {@link Texts}) and lower-cased; {@code null} stays {@code null}. */
    public static String normalize(String email) {
        String trimmed = Texts.normalize(email);
        return trimmed == null ? null : trimmed.toLowerCase(Locale.ROOT);
    }

    /** {@code true} when the normalized address has the accepted shape (length is checked separately). */
    public static boolean hasValidShape(String normalizedEmail) {
        if (normalizedEmail == null) {
            return false;
        }
        var matcher = SHAPE.matcher(normalizedEmail);
        return matcher.matches() && matcher.group(1).length() <= MAX_LOCAL_PART;
    }
}
