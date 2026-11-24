package com.project.lovesecret.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.common.validation.PairCodeFormat;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** SPEC BR-AC-2 / BR-PC-1: format of a generated pair code. */
class PairCodeGeneratorTest {

    /** Same pattern as the {@code ck_users_pair_code} CHECK in V1__create_users.sql. */
    private static final String DB_PATTERN = "^[2-9ABCDEFGHJKMNPQRSTUVWXYZ]{8}$";

    @Test
    void BR_AC_2_alphabetHas31SymbolsWithoutConfusableOnes() {
        assertThat(PairCodeFormat.ALPHABET).hasSize(31).doesNotContain("0", "O", "1", "I", "L");
        assertThat(PairCodeFormat.ALPHABET.chars().distinct().count()).isEqualTo(31);
    }

    @Test
    void BR_AC_2_codeHasEightSymbolsFromTheAlphabet() {
        PairCodeGenerator generator = new PairCodeGenerator();
        for (int i = 0; i < 1_000; i++) {
            assertThat(generator.generate()).matches(DB_PATTERN);
        }
    }

    @Test
    void BR_AC_2_everySymbolCanAppear() {
        PairCodeGenerator generator = new PairCodeGenerator(new Random(42));
        Set<Character> seen = new HashSet<>();
        for (int i = 0; i < 500; i++) {
            generator.generate().chars().forEach(c -> seen.add((char) c));
        }
        assertThat(seen).hasSize(31);
    }
}
