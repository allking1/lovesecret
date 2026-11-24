package com.project.lovesecret.common.validation;

import com.project.lovesecret.common.config.LimitsProperties;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** Checks {@link PasswordText}. Created by Spring's validator, which injects the configured limits. */
public class PasswordTextValidator implements ConstraintValidator<PasswordText, String> {

    private final LimitsProperties limits;

    public PasswordTextValidator(LimitsProperties limits) {
        this.limits = limits;
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isEmpty()) {
            return reject(context, "Không được để trống.");
        }
        int length = Passwords.length(value);
        int min = limits.password().min();
        int max = limits.password().max();
        if (length < min || length > max) {
            return reject(context, "Mật khẩu cần từ " + min + " đến " + max + " ký tự.");
        }
        if (!Passwords.fitsBcrypt(value)) {
            return reject(context, "Mật khẩu quá dài: chữ có dấu và emoji chiếm nhiều chỗ hơn, hãy rút ngắn lại.");
        }
        return true;
    }

    private static boolean reject(ConstraintValidatorContext context, String message) {
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
        return false;
    }
}
