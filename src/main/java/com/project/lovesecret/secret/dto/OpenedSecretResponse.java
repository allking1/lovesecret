package com.project.lovesecret.secret.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.project.lovesecret.secret.entity.SecretStatus;
import java.time.Instant;

/**
 * The partner's Secret the reader opened (BR-SC-7, BR-SC-11).
 *
 * @param mine always {@code false}
 * @param status always OPENED
 * @param title absent when there is none (BR-SC-14)
 * @param price the stars the reader paid
 * @param writtenAt when the author wrote it (also the "written" time of a saved copy, BR-SV-1)
 * @param savedItemId only once the reader saved it
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OpenedSecretResponse(
        long id,
        boolean mine,
        SecretStatus status,
        String title,
        String content,
        int price,
        Instant writtenAt,
        Instant openedAt,
        Long savedItemId)
        implements SecretResponse {}
