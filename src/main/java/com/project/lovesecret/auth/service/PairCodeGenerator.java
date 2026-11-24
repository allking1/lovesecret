package com.project.lovesecret.auth.service;

import com.project.lovesecret.common.validation.PairCodeFormat;
import java.security.SecureRandom;
import java.util.random.RandomGenerator;
import org.springframework.stereotype.Component;

/**
 * Random pair codes (SPEC BR-AC-2, BR-PC-1) in the {@link PairCodeFormat}, drawn with
 * {@link SecureRandom} so codes cannot be predicted. Uniqueness is guaranteed by
 * {@code uk_users_pair_code}; a clash is retried by the caller.
 */
@Component
public class PairCodeGenerator {

    private final RandomGenerator random;

    public PairCodeGenerator() {
        this(new SecureRandom());
    }

    PairCodeGenerator(RandomGenerator random) {
        this.random = random;
    }

    public String generate() {
        String alphabet = PairCodeFormat.ALPHABET;
        StringBuilder code = new StringBuilder(PairCodeFormat.LENGTH);
        for (int i = 0; i < PairCodeFormat.LENGTH; i++) {
            code.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return code.toString();
    }
}
