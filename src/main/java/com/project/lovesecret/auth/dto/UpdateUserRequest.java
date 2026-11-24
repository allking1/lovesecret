package com.project.lovesecret.auth.dto;

import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;

/** {@code PATCH /api/users/me}: the display name is the only editable field (BR-AC-4). */
public record UpdateUserRequest(
        @BoundedText(TextLimit.DISPLAY_NAME) String displayName) {}
