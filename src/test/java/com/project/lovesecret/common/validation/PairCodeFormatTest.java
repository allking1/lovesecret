package com.project.lovesecret.common.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** SPEC BR-PC-1: what a typed pair code is normalized to, and which codes are well formed. */
class PairCodeFormatTest {

    @ParameterizedTest
    @CsvSource({
        "K7M2-QX9P, K7M2QX9P",
        "k7m2qx9p, K7M2QX9P",
        "' k7m2 - qx9p ', K7M2QX9P",
        "K7M2 QX9P, K7M2QX9P", // NBSP from a copy-paste
    })
    void BR_PC_1_dashesSpacesAndCaseAreIgnored(String typed, String normalized) {
        assertThat(PairCodeFormat.normalize(typed)).isEqualTo(normalized);
        assertThat(PairCodeFormat.isValid(PairCodeFormat.normalize(typed))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "K7M2QX90", // 0
                "K7M2QX9O", // O
                "K7M2QX91", // 1
                "K7M2QX9I", // I
                "K7M2QX9L", // L (also typed as lower-case l)
                "K7M2QX9", // 7 symbols
                "K7M2QX9PP", // 9 symbols
                "K7M2_QX9P",
                "K7M2QX9É",
                ""
            })
    void BR_PC_1_confusableSymbolsAndWrongLengthsAreInvalid(String code) {
        assertThat(PairCodeFormat.isValid(PairCodeFormat.normalize(code))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"k7m2qx9l"})
    void BR_PC_1_lowerCaseLIsStillTheExcludedL(String code) {
        assertThat(PairCodeFormat.isValid(PairCodeFormat.normalize(code))).isFalse();
    }
}
