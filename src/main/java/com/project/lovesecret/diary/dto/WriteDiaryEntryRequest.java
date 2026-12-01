package com.project.lovesecret.diary.dto;

import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;

/** {@code POST /api/diary-entries} (BR-DI-1). */
public record WriteDiaryEntryRequest(
        @BoundedText(TextLimit.DIARY_CONTENT) String content) {}
