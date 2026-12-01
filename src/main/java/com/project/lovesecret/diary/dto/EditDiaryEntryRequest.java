package com.project.lovesecret.diary.dto;

import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;

/** {@code PATCH /api/diary-entries/{id}} (BR-DI-2): the text is the only thing that can change. */
public record EditDiaryEntryRequest(
        @BoundedText(TextLimit.DIARY_CONTENT) String content) {}
