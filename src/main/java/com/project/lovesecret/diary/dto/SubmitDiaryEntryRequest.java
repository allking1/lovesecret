package com.project.lovesecret.diary.dto;

import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;

/**
 * {@code POST /api/diary-entries/{id}/submit} (BR-DI-8): the final text of a page being rewritten, posted with
 * it so that what the 5 minutes start on is exactly what the author last saw.
 */
public record SubmitDiaryEntryRequest(
        @BoundedText(TextLimit.DIARY_CONTENT) String content) {}
