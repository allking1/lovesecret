package com.project.lovesecret.saved.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.project.lovesecret.saved.api.SourceType;
import java.time.Instant;

/**
 * One saved copy, as its owner sees it (BR-SV-1).
 *
 * @param authorName the author's current display name
 * @param title absent for diary entries, which have none
 * @param writtenAt when the original was written
 * @param sourceExists {@code false} once the original was deleted: unsaving then loses the item for good,
 *     so the page asks first (BR-SV-3)
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SavedItemResponse(
        long id,
        SourceType sourceType,
        long sourceId,
        String authorName,
        String title,
        String content,
        Instant writtenAt,
        Instant savedAt,
        boolean sourceExists) {}
