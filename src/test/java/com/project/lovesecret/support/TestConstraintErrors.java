package com.project.lovesecret.support;

import com.project.lovesecret.common.error.ConstraintErrorMapping;
import com.project.lovesecret.common.error.ErrorCode;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Test-only constraint mapping used by {@link TestErrorController}'s fake database errors. */
@Component
class TestConstraintErrors implements ConstraintErrorMapping {

    @Override
    public Map<String, ConstraintError> errors() {
        return Map.of("uk_test_name", new ConstraintError(ErrorCode.VALIDATION_ERROR, "name"));
    }
}
