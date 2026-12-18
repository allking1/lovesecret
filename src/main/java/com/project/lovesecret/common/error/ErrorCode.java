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
    CURRENT_PASSWORD_INCORRECT(HttpStatus.BAD_REQUEST, CLIENT, "Mật khẩu hiện tại không đúng."),

    // --- Pairing (SPEC 5.1) ---
    /** BR-PR-1 (sender already in a couple) and BR-PR-11 (receiver paired before accepting). */
    ALREADY_PAIRED(HttpStatus.CONFLICT, CLIENT, "Bạn đã ghép đôi rồi."),
    /** BR-PR-2. */
    OUTGOING_PAIR_REQUEST_PENDING(
            HttpStatus.CONFLICT,
            CLIENT,
            "Bạn đang có một lời mời chờ trả lời. Hủy lời mời đó trước khi gửi lời mời mới."),
    /** BR-PR-3. */
    INCOMING_PAIR_REQUESTS_PENDING(
            HttpStatus.CONFLICT, CLIENT, "Bạn còn lời mời chưa trả lời. Hãy đồng ý hoặc từ chối trước."),
    /** BR-PR-4 / BR-PR-5: one answer whatever the reason, so nothing about the code leaks. */
    PAIR_REQUEST_REJECTED(HttpStatus.UNPROCESSABLE_CONTENT, CLIENT, "Không thể gửi yêu cầu tới mã này."),
    /** BR-PR-6. */
    PAIR_REQUEST_DAILY_LIMIT(
            HttpStatus.TOO_MANY_REQUESTS, CLIENT, "Hôm nay bạn đã gửi đủ lời mời. Hãy thử lại vào ngày mai."),
    /** BR-PC-3. */
    PAIR_CODE_CHANGE_DAILY_LIMIT(
            HttpStatus.TOO_MANY_REQUESTS, CLIENT, "Hôm nay bạn đã đổi mã đủ số lần. Hãy thử lại vào ngày mai."),
    /**
     * Accepted, declined, cancelled or overdue already (BR-PR-8, BR-PR-11). The pairing module puts the
     * request's current status into the message (BR-PR-15); this text is only the fallback.
     */
    PAIR_REQUEST_NOT_PENDING(HttpStatus.CONFLICT, CLIENT, "Lời mời này vừa thay đổi. Hãy tải lại trang."),
    /** A feature that needs a couple, called by someone without one (SPEC 5). A 403, hence SYSTEM. */
    NOT_IN_COUPLE(HttpStatus.FORBIDDEN, SYSTEM, "Bạn chưa ghép đôi."),
    /** A write while the couple is PAUSED (BR-BR-2). */
    COUPLE_PAUSED(HttpStatus.CONFLICT, CLIENT, "Cặp đôi đang tạm ngưng nên không thể thay đổi dữ liệu."),

    // --- Breakup (SPEC 5.7) ---
    /**
     * BR-BR-3: only the person who pressed "Chia tay" may restore; the partner sees the couple, hence 403 and, like
     * every 403, a SYSTEM error (the partner cannot fix it).
     */
    RESTORE_NOT_ALLOWED(HttpStatus.FORBIDDEN, SYSTEM, "Chỉ người bấm chia tay mới khôi phục được."),
    /**
     * BR-BR-3: from {@code pausedAt + breakup.pause-duration} on, even before the job records ENDED. The breakup
     * module puts the configured length into the message.
     */
    RESTORE_WINDOW_CLOSED(HttpStatus.CONFLICT, CLIENT, "Đã quá hạn khôi phục nên không khôi phục được nữa."),

    // --- Events (SPEC 5.2) ---
    /** BR-EV-8: the person already has {@code limits.events-per-user} events; the service puts the number in. */
    EVENT_LIMIT_REACHED(
            HttpStatus.CONFLICT, CLIENT, "Bạn đã có đủ số sự kiện tối đa. Xóa bớt một sự kiện để thêm sự kiện mới."),

    // --- Diary (SPEC 5.3) and Secrets (SPEC 5.6) ---
    /**
     * Changing the partner's writing that the caller can see: a PUBLISHED diary entry (BR-DI-3), a SEALED or OPENED
     * Secret. Their EDITABLE or DRAFT entry, or PRIVATE Secret, is a 404 instead: the caller must not learn it exists
     * (SPEC §7.1). A SYSTEM error, so one generic sentence for both features.
     */
    NOT_AUTHOR(HttpStatus.FORBIDDEN, SYSTEM, "Chỉ người viết mới thay đổi được bài này."),
    /**
     * The entry is PUBLISHED (its 5 minutes ran out, or the author pressed "Đăng ngay"), or the partner already
     * saved it (only possible right at the end of the window, SPEC §7.2). The diary module gives each case its
     * own message, naming the refused action and, for the window, its length (BR-DI-3).
     */
    DIARY_EDIT_WINDOW_CLOSED(
            HttpStatus.CONFLICT, CLIENT, "Trang này đã hiện cho người kia đọc nên không thể thay đổi nữa."),

    // --- Saved items (SPEC 5.9) ---
    /** BR-SV-2: each item can be saved once; also two saves at the same moment. */
    ALREADY_SAVED(HttpStatus.CONFLICT, CLIENT, "Bạn đã lưu mục này rồi. Xem lại trong trang Đã lưu."),
    /** BR-SV-1: only the partner's writing can be saved; one's own stays in one's own pages. */
    CANNOT_SAVE_OWN(
            HttpStatus.FORBIDDEN,
            SYSTEM,
            "Bạn chỉ lưu được bài của người kia. Bài của chính bạn không cần lưu: nó vẫn ở trong mục của bạn."),

    // --- Stars (SPEC 5.5) ---
    /**
     * BR-SG-2: the stars would pass today's {@code star.daily-limit}. The star module says how many are left
     * (none: come back tomorrow; some: choose at most that many).
     */
    STAR_DAILY_LIMIT(HttpStatus.TOO_MANY_REQUESTS, CLIENT, "Hôm nay bạn đã tặng đủ số sao rồi, mai tặng tiếp nhé."),

    // --- Secrets (SPEC 5.6) ---
    /**
     * BR-SC-10: editing, changing the price of or withdrawing a Secret the partner already opened. The secret module
     * names the refused action.
     */
    SECRET_ALREADY_OPENED(HttpStatus.CONFLICT, CLIENT, "Bí mật này đã được mở nên không thay đổi được nữa."),
    /** BR-SC-8: the price the reader saw is no longer the price. The secret module puts the new price in. */
    SECRET_PRICE_CHANGED(HttpStatus.CONFLICT, CLIENT, "Giá Bí mật vừa thay đổi. Xem lại giá mới rồi mở nhé."),
    /** BR-SC-6: fewer stars than the price. The secret module says how many the reader has and still needs. */
    NOT_ENOUGH_STARS(HttpStatus.CONFLICT, CLIENT, "Bạn chưa đủ sao để mở Bí mật này."),
    /** BR-SV-1: saving the partner's Secret while it is still SEALED. */
    SECRET_NOT_OPENED(HttpStatus.CONFLICT, CLIENT, "Mở Bí mật trước rồi mới lưu được nhé.");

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
