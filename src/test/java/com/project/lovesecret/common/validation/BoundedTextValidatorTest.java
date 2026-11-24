package com.project.lovesecret.common.validation;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorFactory;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.text.Normalizer;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** SPEC §6: required text is non-blank and at most N characters, counted as NFC code points. */
class BoundedTextValidatorTest {

    record Status(@BoundedText(TextLimit.STATUS_TEXT) String text) {}

    record SecretTitle(
            @BoundedText(value = TextLimit.SECRET_TITLE, optional = true)
            String title) {}

    record PatchName(
            @BoundedText(value = TextLimit.STATUS_TEXT, omittable = true)
            String name) {}

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        MockEnvironment environment =
                new MockEnvironment().withProperty("status.max-length", "5").withProperty("limits.secret-title", "3");
        var configuration = Validation.byDefaultProvider().configure();
        ConstraintValidatorFactory defaults = configuration.getDefaultConstraintValidatorFactory();
        factory = configuration
                .constraintValidatorFactory(new ConstraintValidatorFactory() {
                    @Override
                    public <T extends ConstraintValidator<?, ?>> T getInstance(Class<T> key) {
                        return key == BoundedTextValidator.class
                                ? key.cast(new BoundedTextValidator(environment))
                                : defaults.getInstance(key);
                    }

                    @Override
                    public void releaseInstance(ConstraintValidator<?, ?> instance) {}
                })
                .buildValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    /** PATCH: a field that was not sent is fine; a field sent blank is still a mistake. */
    @Test
    void omittable_acceptsNullButNotBlank() {
        assertThat(validator.validate(new PatchName(null))).isEmpty();
        assertThat(messages(new PatchName(" "))).containsExactly("Không được để trống.");
        assertThat(messages(new PatchName("toolong"))).containsExactly("Tối đa 5 ký tự.");
    }

    @Test
    void textWithinLimit_isValid() {
        assertThat(validator.validate(new Status("hello"))).isEmpty();
    }

    @Test
    void nullEmptyOrWhitespace_isRejected() {
        assertThat(messages(new Status(null))).containsExactly("Không được để trống.");
        assertThat(messages(new Status(""))).containsExactly("Không được để trống.");
        assertThat(messages(new Status(" \t\n "))).containsExactly("Không được để trống.");
    }

    @Test
    void unicodeSpacesOnly_isRejected() {
        // NBSP, zero-width no-break space (BOM), ideographic space: String.isBlank() misses some of these.
        assertThat(messages(new Status(" ﻿　"))).containsExactly("Không được để trống.");
    }

    @Test
    void unicodeSpacesAtEdges_areNotCounted() {
        assertThat(Texts.length(" ab ")).isEqualTo(2);
        assertThat(validator.validate(new Status(" hello "))).isEmpty();
    }

    @Test
    void controlCharactersAreNotWhitespace_sameAsFrontend() {
        // Java's strip() would remove U+001C but JS trim() keeps it; we follow one shared list.
        assertThat(Texts.length("\u001Cab")).isEqualTo(3);
    }

    @Test
    void textOverLimit_isRejectedWithConfiguredMax() {
        assertThat(messages(new Status("hello!"))).containsExactly("Tối đa 5 ký tự.");
    }

    @Test
    void surroundingWhitespace_isNotCounted() {
        assertThat(validator.validate(new Status("  hello  "))).isEmpty();
    }

    @Test
    void vietnameseNfdAndNfc_countTheSame() {
        String nfc = "Nguyễn"; // 6 characters
        String nfd = Normalizer.normalize(nfc, Normalizer.Form.NFD);
        assertThat(nfd.length()).isGreaterThan(nfc.length());
        assertThat(Texts.length(nfd)).isEqualTo(Texts.length(nfc)).isEqualTo(6);
    }

    @Test
    void emoji_countsAsOneCharacter() {
        String fiveEmoji = "😀😀😀😀😀"; // 10 UTF-16 units, 5 characters
        assertThat(fiveEmoji.length()).isEqualTo(10);
        assertThat(validator.validate(new Status(fiveEmoji))).isEmpty();
    }

    @Test
    void optionalText_acceptsNullAndBlankButStillChecksLength() {
        assertThat(validator.validate(new SecretTitle(null))).isEmpty();
        assertThat(validator.validate(new SecretTitle("   "))).isEmpty();
        assertThat(messages(new SecretTitle("abcd"))).containsExactly("Tối đa 3 ký tự.");
    }

    @Test
    void normalize_stripsAndComposes() {
        String nfd = Normalizer.normalize("  Hà Nội  ", Normalizer.Form.NFD);
        assertThat(Texts.normalize(nfd)).isEqualTo("Hà Nội");
        assertThat(Texts.normalize(null)).isNull();
    }

    private static <T> Set<String> messages(T bean) {
        Set<ConstraintViolation<T>> violations = validator.validate(bean);
        return violations.stream().map(ConstraintViolation::getMessage).collect(java.util.stream.Collectors.toSet());
    }
}
