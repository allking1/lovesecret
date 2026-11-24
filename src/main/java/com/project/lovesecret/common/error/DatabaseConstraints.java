package com.project.lovesecret.common.error;

import java.util.Locale;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;

/**
 * Reads which constraint a database error violated, so code can react to one specific constraint
 * (e.g. retry on {@code uk_users_pair_code}) without parsing driver messages itself.
 */
public final class DatabaseConstraints {

    private DatabaseConstraints() {}

    /** The violation behind {@code error}, if a database constraint caused it. */
    public static Optional<ConstraintViolationException> violation(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                return Optional.of(violation);
            }
        }
        return Optional.empty();
    }

    /** Name of the violated constraint as written in the migration, lower case, without table prefix. */
    public static Optional<String> violatedConstraint(Throwable error) {
        return violation(error).map(v -> normalizeName(v.getConstraintName()));
    }

    public static boolean violates(Throwable error, String constraintName) {
        return violatedConstraint(error)
                .filter(constraintName::equalsIgnoreCase)
                .isPresent();
    }

    public static ConstraintKind kind(Throwable error) {
        return violation(error).map(ConstraintViolationException::getKind).orElse(ConstraintKind.OTHER);
    }

    /** MySQL reports {@code users.uk_users_email}; migrations name it {@code uk_users_email}. */
    static String normalizeName(String name) {
        if (name == null) {
            return null;
        }
        return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }
}
