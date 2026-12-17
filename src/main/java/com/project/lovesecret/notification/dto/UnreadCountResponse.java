package com.project.lovesecret.notification.dto;

/**
 * The number on the bell (BR-NT-5).
 *
 * @param pollIntervalMs {@code notification.poll-interval}: when the page should ask again, so the frontend does not
 *     write the 30 seconds down a second time
 */
public record UnreadCountResponse(long count, long pollIntervalMs) {}
