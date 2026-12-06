package com.project.lovesecret.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * BR-SC-2: the price of a Secret, a whole number of stars from 1 to {@code limits.secret-max-price}; missing is
 * also refused. Like {@link BoundedText}, the ceiling lives in configuration, which {@code @Max} cannot read. A
 * fractional number never gets here: the JSON reader refuses it first ({@code accept-float-as-int: false}).
 */
@Documented
@Constraint(validatedBy = SecretPriceValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface SecretPrice {

    String message() default "Giá không hợp lệ.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
