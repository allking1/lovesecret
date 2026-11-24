package com.project.lovesecret.common.validation;

import java.util.Locale;

/**
 * The one definition of the pair code format (SPEC BR-PC-1): 8 symbols from digits and upper-case
 * letters without the easily confused {@code 0 O 1 I L}. Shown as {@code K7M2-QX9P}; typed with or
 * without the dash, in any case. Lives in {@code common} because {@code auth} generates codes and
 * {@code pairing} reads them, and neither may depend on the other's internals.
 */
public final class PairCodeFormat {

    /** 31 symbols; the {@code ck_users_pair_code} CHECK uses the same set. */
    public static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";

    /** Part of the code format, not configuration (SPEC §6). */
    public static final int LENGTH = 8;

    private static final char DASH = '-';

    private PairCodeFormat() {}

    /** Removes whitespace and dashes and upper-cases; {@code null} stays {@code null}. */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        StringBuilder code = new StringBuilder(raw.length());
        raw.codePoints()
                .filter(c -> c != DASH && !Character.isWhitespace(c) && !Character.isSpaceChar(c))
                .forEach(code::appendCodePoint);
        return code.toString().toUpperCase(Locale.ROOT);
    }

    /** {@code true} when an already {@link #normalize normalized} code has the BR-PC-1 shape. */
    public static boolean isValid(String normalized) {
        return normalized != null
                && normalized.length() == LENGTH
                && normalized.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0);
    }
}
