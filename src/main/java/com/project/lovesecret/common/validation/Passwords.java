package com.project.lovesecret.common.validation;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;

/**
 * The one definition of a password's form (SPEC BR-AC-3). Unlike other texts a password is
 * <b>not</b> trimmed (spaces may be part of it); it is normalized to NFC so the same password typed on
 * a system that produces decomposed Vietnamese accents (NFD) still matches.
 */
public final class Passwords {

    /**
     * BCrypt only uses the first 72 bytes and Spring Security refuses longer input. A property of the
     * algorithm, not a business number, so it is not in configuration.
     */
    public static final int MAX_BYTES = 72;

    private Passwords() {}

    /** NFC form, not trimmed; {@code null} stays {@code null}. */
    public static String normalize(String password) {
        return password == null ? null : Normalizer.normalize(password, Normalizer.Form.NFC);
    }

    /** Length in code points of the normalized password. */
    public static int length(String password) {
        String normalized = normalize(password);
        return normalized == null ? 0 : normalized.codePointCount(0, normalized.length());
    }

    /** UTF-8 size of the normalized password. */
    public static int byteLength(String password) {
        String normalized = normalize(password);
        return normalized == null ? 0 : normalized.getBytes(StandardCharsets.UTF_8).length;
    }

    /** {@code true} when BCrypt can hash it: at most {@link #MAX_BYTES} bytes after normalization. */
    public static boolean fitsBcrypt(String password) {
        return byteLength(password) <= MAX_BYTES;
    }
}
