package com.project.lovesecret.diary.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/**
 * One diary page as the caller sees it (BR-DI-2…4). Fields that do not apply are left out of the JSON, and
 * nothing here is hidden from the caller: the partner never receives an EDITABLE page at all.
 *
 * @param mine written by the caller
 * @param authorName the author's current display name
 * @param editableUntil only on the caller's own EDITABLE page: when it becomes PUBLISHED
 * @param editRemainingMs same moment as milliseconds left by the server clock, so the page can count down
 *     without trusting the device clock
 * @param savedItemId only on the partner's page, once the caller saved it (BR-DI-4)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DiaryEntryResponse(
        long id,
        boolean mine,
        String authorName,
        String content,
        Instant createdAt,
        Instant editableUntil,
        Long editRemainingMs,
        Long savedItemId) {}
