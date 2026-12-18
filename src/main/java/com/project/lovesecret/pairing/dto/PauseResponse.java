package com.project.lovesecret.pairing.dto;

import java.time.Instant;

/**
 * The breakup in progress of a PAUSED couple (BR-BR-1, BR-BR-3).
 *
 * @param initiatedByMe whether the caller pressed "Chia tay": only they may restore
 * @param restoreUntil the first instant the couple can no longer be restored (counts as ENDED from then on)
 * @param remainingMs time left until {@code restoreUntil} by the server's clock, never negative
 */
public record PauseResponse(boolean initiatedByMe, Instant pausedAt, Instant restoreUntil, long remainingMs) {}
