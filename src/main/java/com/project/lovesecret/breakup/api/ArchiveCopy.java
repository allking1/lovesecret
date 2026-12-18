package com.project.lovesecret.breakup.api;

import java.time.Instant;

/**
 * One piece of writing copied into an archive (BR-BR-4): a copy, never a reference, since the original is deleted
 * right after (BR-BR-5).
 *
 * @param title Secrets only; {@code null} for diary pages and untitled Secrets
 * @param writtenAt when the original was written (for a Secret, when its author wrote it, BR-SC-11)
 */
public record ArchiveCopy(
        ArchiveItemType type,
        ArchiveOrigin origin,
        long authorId,
        String title,
        String content,
        ArchiveItemState state,
        Instant writtenAt) {}
