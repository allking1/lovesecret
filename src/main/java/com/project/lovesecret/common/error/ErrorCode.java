package com.project.lovesecret.common.error;

import org.springframework.http.HttpStatus;

/**
 * Every error the API can return (SPEC §2). One place for the stable {@code code}, its HTTP
 * status and the Vietnamese message shown to the user. Feature slices add their own codes here.
 */
public enum ErrorCode {

    // --- Generic ---
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "Dữ liệu không hợp lệ."),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Bạn cần đăng nhập để tiếp tục."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này."),
    CSRF_INVALID(HttpStatus.FORBIDDEN, "Phiên làm việc không hợp lệ, vui lòng tải lại trang."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy dữ liệu."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Thao tác không được hỗ trợ."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Định dạng dữ liệu không được hỗ trợ."),
    /** Any other client error raised by the framework (406, 413…); the original status is kept. */
    REQUEST_REJECTED(HttpStatus.BAD_REQUEST, "Yêu cầu không hợp lệ."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Đã có lỗi xảy ra, vui lòng thử lại sau.");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    /**
     * The {@code code} to report for a 4xx raised by Spring MVC itself (no handler, wrong
     * method…). Only picks the code; the response keeps the framework's original status.
     */
    public static ErrorCode forClientStatus(int status) {
        return switch (status) {
            case 400 -> VALIDATION_ERROR;
            case 401 -> UNAUTHENTICATED;
            case 403 -> FORBIDDEN;
            case 404 -> NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            default -> REQUEST_REJECTED;
        };
    }

    public HttpStatus status() {
        return status;
    }

    public String message() {
        return message;
    }
}
