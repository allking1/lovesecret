package com.project.lovesecret.secret.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.project.lovesecret.secret.entity.SecretStatus;
import java.time.Instant;

/**
 * BR-SC-2: the partner's SEALED Secret as the reader sees it: that it exists, its title and price. No content field
 * at all, and no time but the sealing (so edits of the hidden content leave no trace, BR-SC-3).
 *
 * @param mine always {@code false}
 * @param status always SEALED
 * @param title absent when there is none (BR-SC-14)
 * @param price the price to send back when opening (BR-SC-8)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SealedSecretResponse(
        long id, boolean mine, SecretStatus status, String title, int price, Instant sealedAt)
        implements SecretResponse {}
