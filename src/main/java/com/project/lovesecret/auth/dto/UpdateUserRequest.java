package com.project.lovesecret.auth.dto;

import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;

/**
 * {@code PATCH /api/users/me}: only the fields sent are changed. Display name (BR-AC-4) and the
 * "receive pair requests" switch (BR-PR-13). Sending neither is refused by the service (a whole-body
 * error, so it has no {@code fields} entry).
 */
public record UpdateUserRequest(
        @BoundedText(value = TextLimit.DISPLAY_NAME, omittable = true)
        String displayName,

        Boolean acceptPairRequests) {}
