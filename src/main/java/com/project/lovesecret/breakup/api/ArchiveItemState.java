package com.project.lovesecret.breakup.api;

/**
 * The state of the original when the couple ended, stored in {@code archive_item.state}. A diary page is
 * {@link #DRAFT} (never published) or {@link #PUBLISHED}; a Secret keeps its own status. A saved copy is always
 * PUBLISHED or OPENED, the only states that can be saved (BR-SV-1).
 */
public enum ArchiveItemState {
    DRAFT,
    PUBLISHED,
    PRIVATE,
    SEALED,
    OPENED
}
