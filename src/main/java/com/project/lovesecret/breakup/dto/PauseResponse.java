package com.project.lovesecret.breakup.dto;

import java.time.Instant;

/**
 * The breakup in progress (BR-BR-1, BR-BR-3); the same shape as {@code breakup} in {@code GET /api/couples/current}.
 *
 * @param initiatedByMe whether the caller pressed "Chia tay": only they may restore
 * @param restoreUntil the first instant the couple can no longer be restored
 * @param remainingMs time left until {@code restoreUntil} by the server's clock, never negative
 */
public record PauseResponse(boolean initiatedByMe, Instant pausedAt, Instant restoreUntil, long remainingMs) {}
