package com.project.lovesecret.common.web;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

/**
 * The opaque {@code nextCursor} of {@link PageResponse}: the {@code (createdAt, id)} of the last item
 * of a page, so the next page is "strictly older than this" in {@code created_at DESC, id DESC} order.
 * Encoded as base64url of {@code epochMicros:id}: micro-seconds because columns are
 * {@code DATETIME(6)}, base64 so clients treat it as a token instead of building one themselves.
 */
public final class Cursor {

    static final String FIELD = "cursor";
    static final String INVALID = "Con trỏ phân trang không hợp lệ.";
    private static final char SEPARATOR = ':';
    /** Latest value a {@code DATETIME(6)} column holds; anything later is not a real position. */
    private static final Instant MAX_DATETIME = Instant.parse("9999-12-31T23:59:59.999999Z");

    private static final long MAX_MICROS = ChronoUnit.MICROS.between(Instant.EPOCH, MAX_DATETIME);

    /** A position in a list ordered by {@code created_at DESC, id DESC}. */
    public record Position(Instant createdAt, long id) {}

    private Cursor() {}

    public static String encode(Instant createdAt, long id) {
        long micros = ChronoUnit.MICROS.between(Instant.EPOCH, createdAt);
        String raw = Long.toString(micros) + SEPARATOR + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * @return {@code null} for a missing cursor (first page)
     * @throws BusinessException {@code VALIDATION_ERROR} on {@code fields.cursor} for anything malformed
     */
    public static Position decode(String cursor) {
        if (cursor == null || cursor.isEmpty()) {
            return null;
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.US_ASCII);
            int separator = raw.indexOf(SEPARATOR);
            if (separator < 0) {
                throw invalid();
            }
            long micros = Long.parseLong(raw.substring(0, separator));
            long id = Long.parseLong(raw.substring(separator + 1));
            if (micros < 0 || micros > MAX_MICROS || id <= 0) {
                throw invalid();
            }
            return new Position(Instant.EPOCH.plus(micros, ChronoUnit.MICROS), id);
        } catch (IllegalArgumentException malformed) { // bad base64, or NumberFormatException
            throw invalid();
        }
    }

    private static BusinessException invalid() {
        return BusinessException.onField(ErrorCode.VALIDATION_ERROR, FIELD, INVALID);
    }
}
