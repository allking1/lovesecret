package com.project.lovesecret.saved.api;

import java.time.Instant;

/**
 * What a {@code SavedItem} copies from its original (BR-SV-1).
 *
 * @param title {@code null} when the original has none (diary entries never do)
 * @param writtenAt when the original was written
 */
public record SavableCopy(long authorId, String title, String content, Instant writtenAt) {}
