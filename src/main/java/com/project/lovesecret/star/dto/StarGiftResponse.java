package com.project.lovesecret.star.dto;

import java.time.Instant;

/**
 * A gift as the giver or the receiver sees it (BR-SG-5, BR-SG-7). Both see the same fields; the other person is
 * always the partner, whose name the page already has.
 */
public record StarGiftResponse(long id, StarGiftDirection direction, int amount, String message, Instant createdAt) {}
