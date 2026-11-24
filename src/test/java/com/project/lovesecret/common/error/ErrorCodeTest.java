package com.project.lovesecret.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** The two message categories of {@code .claude/rules/api-design.md}. */
class ErrorCodeTest {

    /** Auth, permission, "not found" and server errors must never explain themselves. */
    @Test
    void securityAndServerErrors_areSystemCategory() {
        Arrays.stream(ErrorCode.values())
                .filter(code -> code.status().is5xxServerError()
                        || code.status().value() == 401
                        || code.status().value() == 403
                        || code.status().value() == 404)
                .forEach(code -> assertThat(code.category()).as(code.name()).isEqualTo(ErrorCode.Category.SYSTEM));
    }

    @Test
    void everyCodeHasAMessage() {
        Arrays.stream(ErrorCode.values())
                .forEach(code -> assertThat(code.message()).as(code.name()).isNotBlank());
    }

    @Test
    void systemError_cannotCarryACustomMessage() {
        assertThatThrownBy(() -> new BusinessException(ErrorCode.NOT_FOUND, "Secret 42 belongs to couple 7"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void clientError_mayCarryADetailedMessage() {
        BusinessException ex =
                new BusinessException(ErrorCode.VALIDATION_ERROR, "Hôm nay bạn chỉ còn tặng được 3 sao.");
        assertThat(ex.getMessage()).isEqualTo("Hôm nay bạn chỉ còn tặng được 3 sao.");
        assertThat(ex.field()).isNull();
    }

    @Test
    void onField_keepsTheFieldName() {
        BusinessException ex = BusinessException.onField(ErrorCode.VALIDATION_ERROR, "email");
        assertThat(ex.field()).isEqualTo("email");
        assertThat(ex.getMessage()).isEqualTo(ErrorCode.VALIDATION_ERROR.message());
    }
}
