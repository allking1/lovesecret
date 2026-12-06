package com.project.lovesecret.secret.dto;

import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;

/**
 * {@code POST /api/secrets} (BR-SC-1, BR-SC-14): a new PRIVATE Secret.
 *
 * @param title optional; missing, empty or only spaces means no title
 */
public record WriteSecretRequest(
        @BoundedText(value = TextLimit.SECRET_TITLE, optional = true)
        String title,

        @BoundedText(TextLimit.SECRET_CONTENT) String content) {}
