package com.project.lovesecret.common.validation;

import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * The one definition of "text length" used everywhere (SPEC §6): strip surrounding whitespace,
 * normalize to Unicode NFC, then count code points. So "😀" counts as 1, and Vietnamese typed
 * with combining accents (NFD) counts the same as the precomposed form (NFC).
 *
 * <p>Services must store {@link #normalize(String)} of user input so that what is stored is exactly
 * what was measured. {@code static/js/text.js} implements the same rules with the same whitespace
 * set, so the frontend and backend always agree.
 */
public final class Texts {

    /**
     * Whitespace stripped from both ends. Listed explicitly (instead of {@code String.strip()} or
     * JS {@code trim()}, which disagree on NBSP, U+FEFF…) and copied verbatim into {@code text.js}.
     */
    static final String WHITESPACE =
            "\\t\\n\\u000B\\f\\r \\u0085\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF";

    private static final Pattern EDGE_WHITESPACE =
            Pattern.compile("^[" + WHITESPACE + "]+|[" + WHITESPACE + "]+$");

    private Texts() {}

    /** Stripped + NFC form of {@code text}; {@code null} stays {@code null}. */
    public static String normalize(String text) {
        if (text == null) {
            return null;
        }
        String stripped = EDGE_WHITESPACE.matcher(text).replaceAll("");
        return Normalizer.normalize(stripped, Normalizer.Form.NFC);
    }

    /** Length in code points of the normalized text; 0 for {@code null}. */
    public static int length(String text) {
        String normalized = normalize(text);
        return normalized == null ? 0 : normalized.codePointCount(0, normalized.length());
    }

    /** {@code true} when the text is {@code null} or only whitespace (including NBSP etc.). */
    public static boolean isBlank(String text) {
        return length(text) == 0;
    }
}
