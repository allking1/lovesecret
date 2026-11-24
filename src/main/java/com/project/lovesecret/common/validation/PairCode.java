package com.project.lovesecret.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A pair code as typed by a user (SPEC BR-PC-1), checked with {@link PairCodeFormat} after removing
 * dashes and spaces. A wrong format is a 400 on the field and is not counted toward the daily send
 * limit (BR-PR-6): it cannot reveal anything about existing codes.
 */
@Documented
@Constraint(validatedBy = PairCodeValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface PairCode {

    String message() default PairCodeValidator.WRONG_FORMAT;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
