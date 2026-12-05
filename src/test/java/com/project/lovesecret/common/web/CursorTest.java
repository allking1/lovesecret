package com.project.lovesecret.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The opaque pagination cursor of every list. */
class CursorTest {

    @Test
    void roundTripKeepsMicroseconds() {
        Instant createdAt = Instant.parse("2026-11-17T02:00:00.123456Z");

        Cursor.Position position = Cursor.decode(Cursor.encode(createdAt, 42));

        assertThat(position).isEqualTo(new Cursor.Position(createdAt, 42));
    }

    @Test
    void missingCursorMeansFirstPage() {
        assertThat(Cursor.decode(null)).isNull();
        assertThat(Cursor.decode("")).isNull();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "not base64!",
                "bm8tc2VwYXJhdG9y",
                "YWJjOjEy",
                "MTI6eHl6",
                "LTE6MQ",
                "MTow",
                "OTIyMzM3MjAzNjg1NDc3NTgwNzox"
            })
    void malformedCursor_isAValidationErrorOnTheField(String cursor) {
        assertThatThrownBy(() -> Cursor.decode(cursor)).isInstanceOfSatisfying(BusinessException.class, e -> {
            assertThat(e.errorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
            assertThat(e.field()).isEqualTo("cursor");
        });
    }

    @Test
    void encodedCursorIsUrlSafe() {
        String cursor = Cursor.encode(Instant.parse("2026-11-17T02:00:00Z"), Long.MAX_VALUE);

        assertThat(cursor).matches("[A-Za-z0-9_-]+");
        assertThat(new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.US_ASCII))
                .endsWith(":" + Long.MAX_VALUE);
    }

    // --- date cursor (lists ordered by a calendar date, e.g. events by next milestone) ---

    @Test
    void dateCursor_roundTrip() {
        LocalDate date = LocalDate.of(2027, 2, 14);

        assertThat(Cursor.decodeDate(Cursor.encode(date, 42))).isEqualTo(new Cursor.DatePosition(date, 42));
        assertThat(Cursor.decodeDate(null)).isNull();
        assertThat(Cursor.decodeDate("")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"not base64!", "YWJjOjEy", "MTow", "LTk5OTk5OTk5OjE", "OTk5OTk5OTk6MQ"})
    void dateCursor_malformedOrOutOfRange_isAValidationErrorOnTheField(String cursor) {
        // "LTk5OTk5OTk5OjE" = "-99999999:1", "OTk5OTk5OTk6MQ" = "99999999:1": outside what a DATE column holds.
        assertThatThrownBy(() -> Cursor.decodeDate(cursor)).isInstanceOfSatisfying(BusinessException.class, e -> {
            assertThat(e.errorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
            assertThat(e.field()).isEqualTo("cursor");
        });
    }
}
