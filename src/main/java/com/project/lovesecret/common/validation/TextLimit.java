package com.project.lovesecret.common.validation;

/**
 * Text fields with a configurable maximum length (SPEC §6). Each constant names the configuration
 * key holding its limit, so limits stay in {@code application.yml} and {@code common} does not
 * depend on feature packages. A test checks that every key resolves to a positive number.
 */
public enum TextLimit {
    EMAIL("limits.email"),
    DISPLAY_NAME("limits.display-name"),
    EVENT_NAME("limits.event-name"),
    DIARY_CONTENT("limits.diary-content"),
    STATUS_TEXT("status.max-length"),
    STAR_MESSAGE("limits.star-message"),
    SECRET_TITLE("limits.secret-title"),
    SECRET_CONTENT("limits.secret-content");

    private final String propertyKey;

    TextLimit(String propertyKey) {
        this.propertyKey = propertyKey;
    }

    public String propertyKey() {
        return propertyKey;
    }
}
