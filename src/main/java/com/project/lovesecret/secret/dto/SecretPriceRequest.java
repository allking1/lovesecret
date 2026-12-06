package com.project.lovesecret.secret.dto;

import com.project.lovesecret.common.validation.SecretPrice;

/** {@code PUT /api/secrets/{id}/price} (BR-SC-2, BR-SC-4): seal a PRIVATE Secret, or change the price of a SEALED one. */
public record SecretPriceRequest(@SecretPrice Integer price) {}
