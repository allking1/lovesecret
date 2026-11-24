package com.project.lovesecret.common.error;

import static com.project.lovesecret.common.error.ErrorCode.Category.CLIENT;
import static com.project.lovesecret.common.error.ErrorCode.Category.SYSTEM;

import org.springframework.http.HttpStatus;

/**
 * Every error the API can return (SPEC §2). One place for the stable {@code code}, its HTTP status,
 * its {@link Category} and the Vietnamese message shown to the user. Feature slices add their own
 * codes here.
 */
public enum ErrorCode {

    // --- Generic ---
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, CLIENT, "Dữ liệu không hợp lệ."),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, SYSTEM, "Bạn cần đăng nhập để tiếp tục."),
    FORBIDDEN(HttpStatus.FORBIDDEN, SYSTEM, "Bạn không có quyền thực hiện thao tác này."),
    CSRF_INVALID(HttpStatus.FORBIDDEN, SYSTEM, "Phiên làm việc không hợp lệ, vui lòng tải lại trang."),
    NOT_FOUND(HttpStatus.NOT_FOUND, SYSTEM, "Không tìm thấy dữ liệu."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, SYSTEM, "Thao tác không được hỗ trợ."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, SYSTEM, "Định dạng dữ liệu không được hỗ trợ."),
    /** Two requests changed the same data at once and the database refused one of them. */
    CONFLICT(HttpStatus.CONFLICT, SYSTEM, "Dữ liệu vừa thay đổi, vui lòng thử lại."),
    /** Any other client error raised by the framework (406, 413…); the original status is kept. */
    REQUEST_REJECTED(HttpStatus.BAD_REQUEST, SYSTEM, "Yêu cầu không hợp lệ."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, SYSTEM, "Đã có lỗi xảy ra, vui lòng thử lại sau."),

    // --- Accounts (SPEC 5.1) ---
    EMAIL_TAKEN(HttpStatus.CONFLICT, CLIENT, "Email này đã được dùng cho một tài khoản khác."),
    /** Same text whether the e-mail exists or the password is wrong (BR-AC-5). */
    BAD_CREDENTIALS(HttpStatus.UNAUTHORIZED, SYSTEM, "Email hoặc mật khẩu không đúng."),
    /** The service puts the remaining minutes into the message. */
    LOGIN_LOCKED(HttpStatus.TOO_MANY_REQUESTS, CLIENT, "Bạn đã nhập sai quá nhiều lần. Hãy thử lại sau ít phút."),
    CURRENT_PASSWORD_INCORRECT(HttpStatus.BAD_REQUEST, CLIENT, "Mật khẩu hiện tại không đúng.");

    /**
     * Who can act on the error, which decides how much the message may say
     * ({@code .claude/rules/api-design.md}).
     */
    public enum Category {
        /** The user can fix it (wrong input, e-mail already used, daily limit): say exactly what is wrong. */
        CLIENT,
        /**
         * Server, security or unexpected conflict: the message stays generic and never carries details,
         * so it cannot reveal how the system works.
         */
        SYSTEM
    }

    private final HttpStatus status;
    private final Category category;
    private final String message;

    ErrorCode(HttpStatus status, Category category, String message) {
        this.status = status;
        this.category = category;
        this.message = message;
    }

    /**
     * The {@code code} to report for a 4xx raised by Spring MVC itself (no handler, wrong method…).
     * Only picks the code; the response keeps the framework's original status.
     */
    public static ErrorCode forClientStatus(int status) {
        return switch (status) {
            case 400 -> VALIDATION_ERROR;
            case 401 -> UNAUTHENTICATED;
            case 403 -> FORBIDDEN;
            case 404 -> NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 409 -> CONFLICT;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            default -> REQUEST_REJECTED;
        };
    }

    public HttpStatus status() {
        return status;
    }

    public Category category() {
        return category;
    }

    public String message() {
        return message;
    }
}
