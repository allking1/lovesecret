package com.project.lovesecret.pairing.api;

import java.time.Instant;

/**
 * The time limit of a PAUSED couple (BR-BR-3): implemented by {@code breakup}, which owns
 * {@code breakup.pause-duration}, and used by {@code pairing} wherever a PAUSED couple may already count as ENDED.
 * Declared here so the dependency points from {@code breakup} to {@code pairing.api} only (no module cycle). The
 * implementation must depend on nothing but configuration, so {@code CoupleAccessService} can use it without a bean
 * cycle.
 */
public interface PauseWindow {

    /** The first instant the couple can no longer be restored and counts as ENDED: {@code pausedAt + duration}. */
    Instant restoreUntil(Instant pausedAt);

    /**
     * The latest {@code pausedAt} that is over at {@code now}: a couple paused at or before it counts as ENDED. The
     * same rule as {@link #isOver}, written for SQL conditions ({@code paused_at <= :cutoff}).
     */
    Instant cutoff(Instant now);

    /** Whether a couple paused at {@code pausedAt} counts as ENDED at {@code now} (SPEC §7.3: derived, no job). */
    default boolean isOver(Instant pausedAt, Instant now) {
        return !now.isBefore(restoreUntil(pausedAt));
    }
}
