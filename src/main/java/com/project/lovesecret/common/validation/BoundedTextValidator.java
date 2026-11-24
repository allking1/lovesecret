package com.project.lovesecret.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.springframework.core.env.Environment;

/**
 * Checks {@link BoundedText}. Spring creates this validator and injects {@link Environment}, so the
 * limit is read from configuration at validation time ({@link TextLimitsVerifier} has already
 * checked at startup that every limit exists and is positive).
 *
 * <p>Only Spring's validator can build it, so use {@code @BoundedText} on request DTOs, not on JPA
 * entities (Hibernate entity validation is turned off anyway).
 */
public class BoundedTextValidator implements ConstraintValidator<BoundedText, String> {

    private final Environment environment;
    private TextLimit limit;
    private boolean optional;
    private boolean omittable;

    public BoundedTextValidator(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void initialize(BoundedText annotation) {
        this.limit = annotation.value();
        this.optional = annotation.optional();
        this.omittable = annotation.omittable();
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null && omittable) {
            return true;
        }
        int length = Texts.length(value); // normalizes once; 0 means null or whitespace only
        if (length == 0) {
            return optional || reject(context, "Không được để trống.");
        }
        int max = environment.getRequiredProperty(limit.propertyKey(), Integer.class);
        if (length > max) {
            // The message only contains a number from configuration, never user input,
            // so it is safe to use as a constraint message template.
            return reject(context, "Tối đa " + max + " ký tự.");
        }
        return true;
    }

    private static boolean reject(ConstraintValidatorContext context, String message) {
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
        return false;
    }
}
