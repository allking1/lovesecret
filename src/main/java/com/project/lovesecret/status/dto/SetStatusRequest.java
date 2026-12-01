package com.project.lovesecret.status.dto;

import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;

/** {@code PUT /api/statuses/me} (BR-ST-1). */
public record SetStatusRequest(
        @BoundedText(TextLimit.STATUS_TEXT) String content) {}
