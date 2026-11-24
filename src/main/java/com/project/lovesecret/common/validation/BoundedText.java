package com.project.lovesecret.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Validates a user-entered text against SPEC §6: not blank (unless {@link #optional()}) and at most
 * the configured number of characters, counted with {@link Texts#length(String)}.
 *
 * <p>Use this instead of {@code @NotBlank @Size(max = …)}: the limit lives in configuration, which an
 * annotation attribute cannot read, and {@code @Size} counts UTF-16 units, not characters.
 */
@Documented
@Constraint(validatedBy = BoundedTextValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface BoundedText {

    TextLimit value();

    /** When {@code true}, {@code null} or blank is accepted (e.g. the optional Secret title). */
    boolean optional() default false;

    /**
     * When {@code true}, {@code null} is accepted but a blank value is not: for {@code PATCH} bodies,
     * where a missing field means "leave unchanged" and an empty one is still a mistake.
     */
    boolean omittable() default false;

    String message() default "Nội dung không hợp lệ.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
