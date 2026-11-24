package com.project.lovesecret.auth.service;

import com.project.lovesecret.common.validation.Passwords;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Every password hash and comparison goes through here, so the password form of SPEC BR-AC-3 (NFC,
 * not trimmed, at most 72 bytes) is applied in exactly one place.
 */
@Component
public class PasswordHasher {

    private final PasswordEncoder encoder;

    /** Compared against when the e-mail does not exist, so that case takes as long as a wrong password. */
    private final String dummyHash;

    public PasswordHasher(PasswordEncoder encoder) {
        this.encoder = encoder;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    /** Hash of a password already validated by {@code @PasswordText}. */
    public String hash(String rawPassword) {
        String password = Passwords.normalize(rawPassword);
        if (!Passwords.fitsBcrypt(password)) {
            throw new IllegalArgumentException("Password exceeds " + Passwords.MAX_BYTES + " bytes; validate first");
        }
        return encoder.encode(password);
    }

    /** A password over 72 bytes can never be right; it still costs one BCrypt round to keep timing even. */
    public boolean matches(String rawPassword, String hash) {
        String password = Passwords.normalize(rawPassword);
        if (password == null || !Passwords.fitsBcrypt(password)) {
            spendComparisonTime();
            return false;
        }
        return encoder.matches(password, hash);
    }

    /** Same work as a real comparison, for an e-mail that has no account (BR-AC-5). */
    public void spendComparisonTime() {
        encoder.matches("not-the-password", dummyHash);
    }

    /** Both passwords equal once normalized (a new password must differ from the current one). */
    public static boolean sameText(String first, String second) {
        return Passwords.normalize(first).equals(Passwords.normalize(second));
    }
}
