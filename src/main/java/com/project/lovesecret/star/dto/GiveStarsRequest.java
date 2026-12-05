package com.project.lovesecret.star.dto;

import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * {@code POST /api/star-gifts} (BR-SG-1). The daily total (BR-SG-2) depends on what was already given today, so
 * the service checks it.
 */
public record GiveStarsRequest(
        @NotNull(message = GiveStarsRequest.AMOUNT_TOO_LOW) @Positive(message = GiveStarsRequest.AMOUNT_TOO_LOW)
        Integer amount,

        @BoundedText(TextLimit.STAR_MESSAGE) String message) {

    /** Missing and below 1 have the same fix, so they share the sentence. */
    static final String AMOUNT_TOO_LOW = "Hãy chọn ít nhất 1 sao.";
}
