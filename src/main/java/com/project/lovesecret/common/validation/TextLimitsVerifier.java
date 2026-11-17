package com.project.lovesecret.common.validation;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Fails application startup if any {@link TextLimit} points at a missing or non-positive
 * configuration value. Without this, a typo in a key would only surface as a 500 on the first
 * request that validates that field.
 *
 * <p>Why limits are read by key instead of through the {@code *Properties} records: the limits
 * belong to several features ({@code limits.*}, {@code status.max-length}), and {@code common}
 * must not depend on feature packages. The values themselves are still the ones bound and
 * validated by those records; this class only guarantees the keys line up.
 */
@Component
public class TextLimitsVerifier implements InitializingBean {

    private final Environment environment;

    public TextLimitsVerifier(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        for (TextLimit limit : TextLimit.values()) {
            Integer max = environment.getProperty(limit.propertyKey(), Integer.class);
            if (max == null || max <= 0) {
                throw new IllegalStateException(
                        "Text limit " + limit + " needs a positive value at '" + limit.propertyKey() + "'");
            }
        }
    }
}
