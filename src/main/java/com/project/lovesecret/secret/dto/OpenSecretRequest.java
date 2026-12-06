package com.project.lovesecret.secret.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * {@code POST /api/secrets/{id}/open} (BR-SC-8): the price the reader saw. Not checked against
 * {@code limits.secret-max-price}: it only has to equal the current price, and the ceiling may have been lowered
 * after the Secret was sealed.
 */
public record OpenSecretRequest(
        @NotNull(message = OpenSecretRequest.PRICE_MISSING) @Positive(message = OpenSecretRequest.PRICE_MISSING)
        Integer price) {

    /** Only a page that skipped the price gets this; the reader never types it. */
    static final String PRICE_MISSING = "Hãy gửi kèm giá Bí mật bạn đang thấy.";
}
