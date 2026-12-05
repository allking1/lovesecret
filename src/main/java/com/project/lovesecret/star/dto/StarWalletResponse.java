package com.project.lovesecret.star.dto;

/**
 * The caller's own wallet (BR-SG-7); the partner's is never returned.
 *
 * @param balance stars left to spend
 * @param totalReceived every star received in this couple
 * @param remainingToday stars the caller can still give today (BR-SG-2)
 * @param dailyLimit {@code star.daily-limit}
 */
public record StarWalletResponse(int balance, int totalReceived, int remainingToday, int dailyLimit) {}
