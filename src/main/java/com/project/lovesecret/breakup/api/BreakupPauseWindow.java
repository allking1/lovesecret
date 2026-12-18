package com.project.lovesecret.breakup.api;

import com.project.lovesecret.breakup.service.BreakupWindow;
import com.project.lovesecret.pairing.api.PauseWindow;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** Gives pairing the PAUSED time limit; forwards to {@link BreakupWindow}. */
@Component
class BreakupPauseWindow implements PauseWindow {

    private final BreakupWindow window;

    BreakupPauseWindow(BreakupWindow window) {
        this.window = window;
    }

    @Override
    public Instant restoreUntil(Instant pausedAt) {
        return window.restoreUntil(pausedAt);
    }

    @Override
    public Instant cutoff(Instant now) {
        return window.cutoff(now);
    }
}
