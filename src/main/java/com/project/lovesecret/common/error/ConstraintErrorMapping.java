package com.project.lovesecret.common.error;

import java.util.Map;

/**
 * Turns a database constraint violation into a business error, in one place instead of a
 * {@code try/catch} in every service.
 *
 * <p>Why: a UNIQUE constraint is the real guard against duplicates (two people registering the same
 * e-mail at the same moment both pass the "already exists?" check). The violation surfaces as
 * {@code DataIntegrityViolationException}, and it must be handled <i>outside</i> the transaction,
 * which is already marked rollback-only. {@link GlobalExceptionHandler} does that and looks the
 * constraint up in the mappings every module declares as a bean, so {@code common} never names a
 * feature's tables.
 */
public interface ConstraintErrorMapping {

    /** Constraint name as written in the migration (e.g. {@code uk_users_email}) → error to report. */
    Map<String, ConstraintError> errors();

    /**
     * @param errorCode a {@link ErrorCode.Category#CLIENT} code
     * @param field request field to attach the message to, or {@code null}
     */
    record ConstraintError(ErrorCode errorCode, String field) {}
}
