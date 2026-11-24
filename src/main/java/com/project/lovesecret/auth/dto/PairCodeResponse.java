package com.project.lovesecret.auth.dto;

/**
 * The caller's own pair code (BR-PC-1..3).
 *
 * @param pairCode 8 symbols without the dash, e.g. {@code K7M2QX9P}; pages show it as {@code K7M2-QX9P}
 * @param remainingChangesToday code changes left today (BR-PC-3)
 */
public record PairCodeResponse(String pairCode, int remainingChangesToday) {}
