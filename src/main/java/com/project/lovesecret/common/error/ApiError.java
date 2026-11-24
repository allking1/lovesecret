package com.project.lovesecret.common.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Body of every failed API call (SPEC §2), whatever produced it: a controller, a security filter or
 * a missing static file.
 *
 * @param code stable constant from {@link ErrorCode}
 * @param message Vietnamese text for the user; generic for {@link ErrorCode.Category#SYSTEM} codes
 * @param fields field name → Vietnamese message, for errors tied to an input (validation, e-mail
 *     already used…); absent otherwise
 * @param traceId request id from the log, only on 5xx, so a reported error can be found without the
 *     response revealing anything internal
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(String code, String message, Map<String, String> fields, String traceId) {

    public static ApiError of(ErrorCode errorCode) {
        return new ApiError(errorCode.name(), errorCode.message(), null, null);
    }

    public static ApiError of(ErrorCode errorCode, String message) {
        return new ApiError(errorCode.name(), message, null, null);
    }

    public static ApiError withFields(ErrorCode errorCode, String message, Map<String, String> fields) {
        return new ApiError(errorCode.name(), message, Collections.unmodifiableMap(new LinkedHashMap<>(fields)), null);
    }

    public static ApiError withTraceId(ErrorCode errorCode, String traceId) {
        return new ApiError(errorCode.name(), errorCode.message(), null, traceId);
    }
}
