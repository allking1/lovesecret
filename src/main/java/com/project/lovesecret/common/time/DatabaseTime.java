package com.project.lovesecret.common.time;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * "Now" at the precision of {@code DATETIME(6)} columns. MySQL rounds anything finer, so an instant
 * with nanoseconds would compare differently before and after a round trip (a cursor, a
 * {@code created_at > :cutoff} check). Read once at the start of an operation and passed down.
 */
public final class DatabaseTime {

    private DatabaseTime() {}

    public static Instant now(Clock clock) {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }
}
