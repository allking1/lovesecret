package com.project.lovesecret.common.error;

/**
 * A rule violation that the API reports as {@link ApiError} (SPEC §2). Throwing it inside a
 * {@code @Transactional} method rolls the transaction back.
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;
    private final String field;

    public BusinessException(ErrorCode errorCode) {
        this(errorCode, null, errorCode.message());
    }

    /**
     * Use when the message needs details, e.g. "Hôm nay bạn chỉ còn tặng được 3 sao.". Only for
     * {@link ErrorCode.Category#CLIENT} codes: a SYSTEM error always keeps its generic message.
     */
    public BusinessException(ErrorCode errorCode, String message) {
        this(errorCode, null, message);
    }

    private BusinessException(ErrorCode errorCode, String field, String message) {
        super(message);
        if (errorCode.category() == ErrorCode.Category.SYSTEM && !message.equals(errorCode.message())) {
            throw new IllegalArgumentException(errorCode + " is a SYSTEM error and must keep its generic message");
        }
        this.errorCode = errorCode;
        this.field = field;
    }

    /** An error about one input, reported in {@code fields} so the page shows it under that input. */
    public static BusinessException onField(ErrorCode errorCode, String field) {
        return new BusinessException(errorCode, field, errorCode.message());
    }

    /** Same, with a more precise message (CLIENT codes only). */
    public static BusinessException onField(ErrorCode errorCode, String field, String message) {
        return new BusinessException(errorCode, field, message);
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    /** Name of the request field the error belongs to, or {@code null}. */
    public String field() {
        return field;
    }
}
