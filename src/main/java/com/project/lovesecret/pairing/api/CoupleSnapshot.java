package com.project.lovesecret.pairing.api;

import java.time.Instant;

/**
 * A live couple (ACTIVE or PAUSED) seen by one of its members, as it is right after a breakup or a restore.
 *
 * @param pausedAt when "Chia tay" was pressed; {@code null} while ACTIVE
 * @param pausedById who pressed it; {@code null} while ACTIVE
 */
public record CoupleSnapshot(
        long coupleId, long me, long partnerId, CoupleState state, Instant pausedAt, Long pausedById) {

    public boolean pausedByMe() {
        return pausedById != null && pausedById == me;
    }
}
