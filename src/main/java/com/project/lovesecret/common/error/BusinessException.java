package com.project.lovesecret.common.error;

/** A rule violation that the API reports as {@code {"code", "message"}} (SPEC §2). */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        this(errorCode, errorCode.message());
    }

    /** Use when the message needs details, e.g. "Hôm nay bạn chỉ còn tặng được 3 sao." */
    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }
}
