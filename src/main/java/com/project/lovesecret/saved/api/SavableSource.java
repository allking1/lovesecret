package com.project.lovesecret.saved.api;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;

/**
 * A module whose writing can be saved (diary, later Secret) implements this, so {@code saved} copies
 * originals without knowing their tables. The dependency points from that module to {@code saved.api},
 * never back: {@code saved} finds the implementations as beans (dependency inversion, no module cycle).
 */
public interface SavableSource {

    /** The one source type this bean serves. */
    SourceType type();

    /**
     * Share-locks the original until the caller's transaction ends and returns what to copy. The lock
     * makes a save queue with the author's edit, withdrawal or deletion of the same original, so the copy
     * always matches the original (SPEC §7.2). Must run inside the caller's transaction.
     *
     * @param coupleId the reader's couple, as checked by {@code CoupleApi.lockForSaving}
     * @param now the save's single "now", for states derived from time (e.g. PUBLISHED)
     * @throws com.project.lovesecret.common.error.BusinessException {@code NOT_FOUND} when the original does
     *     not exist or the reader may not see it; {@code CANNOT_SAVE_OWN} for the reader's own writing; the
     *     source's own error when it is visible but not savable yet
     */
    SavableCopy lockForCopy(long coupleId, long readerId, long sourceId, Instant now);

    /** BR-SV-3: which of {@code sourceIds} still exist in the couple; deleted originals are missing. */
    Set<Long> existing(long coupleId, Collection<Long> sourceIds);
}
