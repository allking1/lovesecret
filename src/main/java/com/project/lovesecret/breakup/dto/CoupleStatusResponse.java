package com.project.lovesecret.breakup.dto;

import com.project.lovesecret.pairing.api.CoupleState;

/**
 * The couple right after a breakup or a restore.
 *
 * @param breakup the breakup in progress while PAUSED; {@code null} once ACTIVE again
 */
public record CoupleStatusResponse(CoupleState status, PauseResponse breakup) {}
