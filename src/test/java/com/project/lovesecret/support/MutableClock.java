package com.project.lovesecret.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A clock tests can set and move forward, to check time windows (5-minute diary edit, 24h status,
 * 72h pause…) without waiting. Safe for concurrency tests: every thread sees the latest value.
 *
 * <p>{@link IntegrationTest} resets it to {@link #initial()} before each test (see
 * {@link ResetClockExtension}), because all integration tests share one Spring context and
 * therefore one clock.
 */
public class MutableClock extends Clock {

    private final AtomicReference<Instant> now; // shared with clocks created by withZone()
    private final Instant initial;
    private final ZoneId zone;

    public MutableClock(Instant initial, ZoneId zone) {
        this(new AtomicReference<>(initial), initial, zone);
    }

    private MutableClock(AtomicReference<Instant> now, Instant initial, ZoneId zone) {
        this.now = now;
        this.initial = initial;
        this.zone = zone;
    }

    /** Set the time using a local date-time in this clock's zone, e.g. 2026-11-17T08:00 in HCM. */
    public void set(LocalDateTime localDateTime) {
        now.set(localDateTime.atZone(zone).toInstant());
    }

    public void setInstant(Instant instant) {
        now.set(instant);
    }

    public void advance(Duration duration) {
        now.updateAndGet(current -> current.plus(duration));
    }

    /** Back to the instant this clock was created with. */
    public void reset() {
        now.set(initial);
    }

    public Instant initial() {
        return initial;
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    /** Same underlying time, different zone: set/advance on either clock affects both. */
    @Override
    public Clock withZone(ZoneId zone) {
        return new MutableClock(now, initial, zone);
    }

    @Override
    public Instant instant() {
        return now.get();
    }
}
