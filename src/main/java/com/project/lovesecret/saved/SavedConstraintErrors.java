package com.project.lovesecret.saved;

import com.project.lovesecret.common.error.ConstraintErrorMapping;
import com.project.lovesecret.common.error.ErrorCode;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Database constraints of the {@code saved} module that mean a business error. Saving inserts without
 * looking first: {@code uk_saved_item_owner_source} is the one guard against saving twice, also when two
 * saves race (BR-SV-2).
 */
@Component
class SavedConstraintErrors implements ConstraintErrorMapping {

    @Override
    public Map<String, ConstraintError> errors() {
        return Map.of("uk_saved_item_owner_source", new ConstraintError(ErrorCode.ALREADY_SAVED, null));
    }
}
