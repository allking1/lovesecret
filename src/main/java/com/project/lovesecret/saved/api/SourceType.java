package com.project.lovesecret.saved.api;

/**
 * What a {@code SavedItem} was copied from (SPEC 5.9), stored in {@code saved_item.source_type}. Each value
 * is served by one {@link SavableSource} bean: diary entries from slice 5, Secrets from slice 8.
 */
public enum SourceType {
    DIARY_ENTRY,
    SECRET
}
