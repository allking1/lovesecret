package com.project.lovesecret.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** Checks {@link PairCode}. */
public class PairCodeValidator implements ConstraintValidator<PairCode, String> {

    static final String WRONG_FORMAT = "Mã ghép đôi gồm 8 ký tự, ví dụ K7M2-QX9P.";
    static final String EMPTY = "Không được để trống.";

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        String code = PairCodeFormat.normalize(value);
        if (code == null || code.isEmpty()) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(EMPTY).addConstraintViolation();
            return false;
        }
        return PairCodeFormat.isValid(code);
    }
}
