package com.project.lovesecret.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** Checks {@link PairCode}. */
public class PairCodeValidator implements ConstraintValidator<PairCode, String> {

    // Names the left-out look-alikes (BR-PC-1): "K7M2QX90" is 8 symbols, yet wrong because of the 0.
    static final String WRONG_FORMAT = "Mã ghép đôi gồm 8 ký tự, không có 0, O, 1, I, L, ví dụ K7M2-QX9P.";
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
