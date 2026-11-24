package com.project.lovesecret.auth.service;

import java.security.SecureRandom;
import java.util.random.RandomGenerator;
import org.springframework.stereotype.Component;

/**
 * Random pair codes (SPEC BR-AC-2, BR-PC-1): 8 symbols from digits and upper-case letters without
 * the easily confused {@code 0 O 1 I L}, drawn with {@link SecureRandom} so codes cannot be predicted.
 * Uniqueness is guaranteed by {@code uk_users_pair_code}; a clash is retried by the caller.
 */
@Component
public class PairCodeGenerator {

    /** 31 symbols; the {@code ck_users_pair_code} CHECK uses the same set. */
    public static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";

    /** Part of the code format, not configuration (SPEC §6). */
    public static final int LENGTH = 8;

    private final RandomGenerator random;

    public PairCodeGenerator() {
        this(new SecureRandom());
    }

    PairCodeGenerator(RandomGenerator random) {
        this.random = random;
    }

    public String generate() {
        StringBuilder code = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }
}
