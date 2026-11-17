package com.project.lovesecret.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/**
 * Error body of every failed API call (SPEC §2). {@code fields} is only present for
 * {@link ErrorCode#VALIDATION_ERROR}: field name → Vietnamese message.
 */
public record ApiError(
        String code,
        String message,
        @JsonInclude(JsonInclude.Include.NON_NULL) Map<String, String> fields) {

    public static ApiError of(ErrorCode errorCode) {
        return new ApiError(errorCode.name(), errorCode.message(), null);
    }

    public static ApiError of(ErrorCode errorCode, String message) {
        return new ApiError(errorCode.name(), message, null);
    }
}
