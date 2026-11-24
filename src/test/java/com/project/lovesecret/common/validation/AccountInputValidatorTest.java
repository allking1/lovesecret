package com.project.lovesecret.common.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.common.config.LimitsProperties;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** SPEC BR-AC-3: the e-mail and password forms, without Spring. */
class AccountInputValidatorTest {

    record EmailInput(@EmailAddress String email) {}

    record PasswordInput(@PasswordText String password) {}

    private static final LimitsProperties LIMITS =
            new LimitsProperties(254, new LimitsProperties.Range(8, 64), 50, 100, 100, 5000, 200, 100, 10000, 1000, 20);

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        var configuration = Validation.byDefaultProvider().configure();
        ConstraintValidatorFactory defaults = configuration.getDefaultConstraintValidatorFactory();
        factory = configuration
                .constraintValidatorFactory(new ConstraintValidatorFactory() {
                    @Override
                    public <T extends ConstraintValidator<?, ?>> T getInstance(Class<T> key) {
                        if (key == EmailAddressValidator.class) {
                            return key.cast(new EmailAddressValidator(LIMITS));
                        }
                        if (key == PasswordTextValidator.class) {
                            return key.cast(new PasswordTextValidator(LIMITS));
                        }
                        return defaults.getInstance(key);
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

    // ---------------------------------------------------------------- e-mail

    @Test
    void BR_AC_3_emailIsTrimmedAndLowerCased() {
        assertThat(Emails.normalize("  An.Nguyen@Mail.COM  ")).isEqualTo("an.nguyen@mail.com");
        assertThat(validator.validate(new EmailInput("  An.Nguyen@Mail.COM "))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"an@mail.com", "an.nguyen+love@sub.mail.vn", "a_b-c@x-y.io"})
    void BR_AC_3_wellFormedEmails_areAccepted(String email) {
        assertThat(validator.validate(new EmailInput(email))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "an",
                "an@",
                "@mail.com",
                "an@mail",
                "an@@mail.com",
                "an mail@x.com",
                ".an@mail.com",
                "an.@mail.com",
                "a..n@mail.com",
                "an@-mail.com",
                "an@mail.c",
                "ân@mail.com",
                "an@mail.com."
            })
    void BR_AC_3_malformedEmails_areRejected(String email) {
        assertThat(messages(validator.validate(new EmailInput(email)))).containsExactly("Email không đúng định dạng.");
    }

    @Test
    void BR_AC_3_blankEmail_isRequired() {
        assertThat(messages(validator.validate(new EmailInput("   ")))).containsExactly("Không được để trống.");
        assertThat(messages(validator.validate(new EmailInput(null)))).containsExactly("Không được để trống.");
    }

    @Test
    void BR_AC_3_emailOver254Characters_isRejected() {
        // labels of at most 63 characters: 62 + 62 + 62 + 59 + "vn" and 4 dots = 251
        String domain = "a".repeat(62) + "." + "b".repeat(62) + "." + "c".repeat(62) + "." + "d".repeat(59) + ".vn";
        String email254 = "an@" + domain;
        assertThat(email254).hasSize(254);
        assertThat(validator.validate(new EmailInput(email254))).isEmpty();
        assertThat(messages(validator.validate(new EmailInput("x" + email254)))).containsExactly("Tối đa 254 ký tự.");
    }

    @Test
    void BR_AC_3_localPartOver64Characters_isRejected() {
        assertThat(validator.validate(new EmailInput("a".repeat(64) + "@mail.com")))
                .isEmpty();
        assertThat(validator.validate(new EmailInput("a".repeat(65) + "@mail.com")))
                .isNotEmpty();
    }

    // ---------------------------------------------------------------- password

    @Test
    void BR_AC_3_passwordLength_8To64Characters() {
        assertThat(messages(validator.validate(new PasswordInput("1234567"))))
                .containsExactly("Mật khẩu cần từ 8 đến 64 ký tự.");
        assertThat(validator.validate(new PasswordInput("12345678"))).isEmpty();
        assertThat(validator.validate(new PasswordInput("a".repeat(64)))).isEmpty();
        assertThat(messages(validator.validate(new PasswordInput("a".repeat(65)))))
                .containsExactly("Mật khẩu cần từ 8 đến 64 ký tự.");
    }

    /** 30 "ệ" are 30 characters (allowed) but 90 bytes: more than BCrypt can hash. */
    @Test
    void BR_AC_3_passwordOver72Bytes_isRejected() {
        String password = "ệ".repeat(30);
        assertThat(Passwords.length(password)).isEqualTo(30);
        assertThat(Passwords.byteLength(password)).isEqualTo(90);
        assertThat(messages(validator.validate(new PasswordInput(password))))
                .containsExactly("Mật khẩu quá dài: chữ có dấu và emoji chiếm nhiều chỗ hơn, hãy rút ngắn lại.");
        assertThat(validator.validate(new PasswordInput("ệ".repeat(24)))).isEmpty(); // 72 bytes
    }

    @Test
    void BR_AC_3_passwordIsNotTrimmed() {
        assertThat(Passwords.normalize("  pass word  ")).isEqualTo("  pass word  ");
        assertThat(validator.validate(new PasswordInput("   1234 "))).isEmpty(); // 8 characters with spaces
    }

    @Test
    void BR_AC_3_decomposedAccents_countLikeComposed() {
        String nfd = Normalizer.normalize("mậtkhẩu1", Normalizer.Form.NFD);
        assertThat(nfd.length()).isGreaterThan(8);
        assertThat(Passwords.length(nfd)).isEqualTo(8);
        assertThat(Passwords.normalize(nfd)).isEqualTo(Normalizer.normalize(nfd, Normalizer.Form.NFC));
    }

    @Test
    void BR_AC_3_emptyPassword_isRequired() {
        assertThat(messages(validator.validate(new PasswordInput("")))).containsExactly("Không được để trống.");
    }

    private static <T> java.util.List<String> messages(Set<ConstraintViolation<T>> violations) {
        return violations.stream().map(ConstraintViolation::getMessage).toList();
    }
}
