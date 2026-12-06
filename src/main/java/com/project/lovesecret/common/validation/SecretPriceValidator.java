package com.project.lovesecret.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.springframework.core.env.Environment;

/**
 * Checks {@link SecretPrice} against {@code limits.secret-max-price}, read when validating (bound and checked
 * positive at startup by {@code LimitsProperties}). Missing, too low and too high share one sentence: the fix is the
 * same, pick a number in the range, and the sentence names the whole range.
 */
public class SecretPriceValidator implements ConstraintValidator<SecretPrice, Integer> {

    static final String MAX_PRICE_KEY = "limits.secret-max-price";

    private static final int MIN_PRICE = 1;

    private final Environment environment;

    public SecretPriceValidator(Environment environment) {
        this.environment = environment;
    }

    @Override
    public boolean isValid(Integer value, ConstraintValidatorContext context) {
        int max = environment.getRequiredProperty(MAX_PRICE_KEY, Integer.class);
        if (value != null && value >= MIN_PRICE && value <= max) {
            return true;
        }
        // Only numbers from code and configuration, never user input, so safe as a message template.
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate("Hãy đặt giá từ " + MIN_PRICE + " đến " + max + " sao.")
                .addConstraintViolation();
        return false;
    }
}
