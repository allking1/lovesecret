package com.project.lovesecret.secret.dto;

import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;

/**
 * {@code PATCH /api/secrets/{id}} (BR-SC-3, BR-SC-14): a missing (or {@code null}) field stays as it is.
 *
 * @param title an empty or spaces-only title removes the title (BR-SC-14)
 * @param content a blank content is still a mistake
 */
public record EditSecretRequest(
        @BoundedText(value = TextLimit.SECRET_TITLE, optional = true)
        String title,

        @BoundedText(value = TextLimit.SECRET_CONTENT, omittable = true)
        String content) {}
