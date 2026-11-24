package com.project.lovesecret.common.validation;

import com.project.lovesecret.common.config.LimitsProperties;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** Checks {@link EmailAddress}. Created by Spring's validator, which injects the configured limits. */
public class EmailAddressValidator implements ConstraintValidator<EmailAddress, String> {

    private final LimitsProperties limits;

    public EmailAddressValidator(LimitsProperties limits) {
        this.limits = limits;
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        String email = Emails.normalize(value);
        if (email == null || email.isEmpty()) {
            return reject(context, "Không được để trống.");
        }
        if (email.length() > limits.email()) {
            // Only a number from configuration goes into the message, never user input.
            return reject(context, "Tối đa " + limits.email() + " ký tự.");
        }
        return Emails.hasValidShape(email) || reject(context, "Email không đúng định dạng.");
    }

    private static boolean reject(ConstraintValidatorContext context, String message) {
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
        return false;
    }
}
