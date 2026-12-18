package com.project.lovesecret.breakup.api;

/** Why an item is in someone's archive (BR-BR-4), stored in {@code archive_item.origin}. */
public enum ArchiveOrigin {
    /** Written by the archive's owner, in any state, and not deleted by them. */
    OWN,
    /** The partner's writing the owner had saved: the copy of the {@code SavedItem}. */
    SAVED
}
