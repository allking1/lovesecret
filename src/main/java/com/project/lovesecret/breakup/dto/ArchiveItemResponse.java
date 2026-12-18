package com.project.lovesecret.breakup.dto;

import com.project.lovesecret.breakup.api.ArchiveItemState;
import com.project.lovesecret.breakup.api.ArchiveOrigin;
import java.time.Instant;

/**
 * A diary page or Secret kept in an archive (BR-BR-4).
 *
 * @param mine written by the archive's owner (origin {@code OWN}); otherwise the partner's writing they had saved
 * @param authorName the author's current display name
 * @param title Secrets only; {@code null} for diary pages and untitled Secrets
 * @param state the state when the couple ended: a {@code DRAFT} page was never published
 */
public record ArchiveItemResponse(
        long id,
        ArchiveOrigin origin,
        boolean mine,
        String authorName,
        String title,
        String content,
        ArchiveItemState state,
        Instant writtenAt) {}
