package com.project.lovesecret.breakup.service;

import com.project.lovesecret.breakup.BreakupProperties;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * The one place that adds {@code breakup.pause-duration} to a breakup (BR-BR-3, CLAUDE.md "Nguyên tắc mở rộng"):
 * restoring is possible while {@code now < pausedAt + duration}; from that instant on the couple counts as ENDED,
 * whether or not the job has run (SPEC §7.3). Depends on configuration only, so pairing can use it (through
 * {@code pairing.api.PauseWindow}) without a bean cycle.
 */
@Component
public class BreakupWindow {

    private final Duration pauseDuration;

    public BreakupWindow(BreakupProperties properties) {
        this.pauseDuration = properties.pauseDuration();
    }

    public Instant restoreUntil(Instant pausedAt) {
        return pausedAt.plus(pauseDuration);
    }

    /** A couple paused at or before this instant is over at {@code now}. */
    public Instant cutoff(Instant now) {
        return now.minus(pauseDuration);
    }

    public Duration pauseDuration() {
        return pauseDuration;
    }
}
