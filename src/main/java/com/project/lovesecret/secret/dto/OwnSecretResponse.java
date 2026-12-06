package com.project.lovesecret.secret.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.project.lovesecret.secret.entity.SecretStatus;
import java.time.Instant;

/**
 * The author's view, in any state. Fields that do not apply to the state are left out. Nothing says whether the
 * partner saved the opened Secret: what the reader keeps is theirs (BR-SC-12, SPEC §10).
 *
 * @param mine always {@code true}
 * @param title absent when there is none (BR-SC-14)
 * @param price absent while PRIVATE; the stars paid once OPENED
 * @param sealedAt absent while PRIVATE
 * @param openedAt only once OPENED
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OwnSecretResponse(
        long id,
        boolean mine,
        String title,
        String content,
        SecretStatus status,
        Integer price,
        Instant createdAt,
        Instant updatedAt,
        Instant sealedAt,
        Instant openedAt)
        implements SecretResponse {}
