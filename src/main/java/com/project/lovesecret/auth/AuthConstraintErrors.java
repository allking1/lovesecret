package com.project.lovesecret.auth;

import com.project.lovesecret.common.error.ConstraintErrorMapping;
import com.project.lovesecret.common.error.ErrorCode;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Database constraints of the {@code auth} module that mean a business error. Two simultaneous
 * registrations with one e-mail both pass the early check; {@code uk_users_email} stops the second,
 * which then gets the same 409 as a normal duplicate (SPEC BR-AC-1).
 */
@Component
class AuthConstraintErrors implements ConstraintErrorMapping {

    @Override
    public Map<String, ConstraintError> errors() {
        return Map.of("uk_users_email", new ConstraintError(ErrorCode.EMAIL_TAKEN, "email"));
    }
}
