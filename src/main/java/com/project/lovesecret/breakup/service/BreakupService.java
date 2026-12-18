package com.project.lovesecret.breakup.service;

import com.project.lovesecret.auth.api.UserApi;
import com.project.lovesecret.breakup.dto.CoupleStatusResponse;
import com.project.lovesecret.breakup.dto.PauseResponse;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.notification.api.NotificationApi;
import com.project.lovesecret.notification.api.NotificationType;
import com.project.lovesecret.pairing.api.CoupleLifecycleApi;
import com.project.lovesecret.pairing.api.CoupleSnapshot;
import com.project.lovesecret.pairing.api.CoupleState;
import com.project.lovesecret.pairing.api.RestoreOutcome;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Chia tay" and "Khôi phục" (SPEC 5.7 BR-BR-1…3). The couple row changes through {@code pairing.api} (one
 * conditional update each, the guard against concurrent changes, SPEC §7.2); the partner's notification is written
 * in the same transaction, so it exists exactly when the change committed. {@code READ_COMMITTED}: after an update
 * that changed nothing, the reason is read from the latest committed row.
 */
@Service
public class BreakupService {

    private final CoupleLifecycleApi couples;
    private final NotificationApi notifications;
    private final UserApi users;
    private final BreakupWindow window;
    private final Clock clock;

    public BreakupService(
            CoupleLifecycleApi couples,
            NotificationApi notifications,
            UserApi users,
            BreakupWindow window,
            Clock clock) {
        this.couples = couples;
        this.notifications = notifications;
        this.users = users;
        this.window = window;
        this.clock = clock;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CoupleStatusResponse pause(long me) {
        return pause(me, DatabaseTime.now(clock));
    }

    /**
     * BR-BR-1: ACTIVE → PAUSED, the partner is told. Pressed again, or second of two people pressing at once:
     * {@code COUPLE_PAUSED} (BR-BR-2). The confirmation step is the page's (BR-BR-1).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CoupleStatusResponse pause(long me, Instant now) {
        CoupleSnapshot couple = couples.pause(me, now);
        String myName = nameOf(me);
        notifications.notify(
                couple.partnerId(),
                NotificationType.BREAKUP_STARTED,
                BreakupTexts.started(myName, window.pauseDuration()),
                now);
        return paused(couple, now);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CoupleStatusResponse restore(long me) {
        return restore(me, DatabaseTime.now(clock));
    }

    /**
     * BR-BR-3: only by the person who pressed "Chia tay", before {@code pausedAt + pause-duration} (even when the job
     * has not recorded ENDED yet). The partner is told. Restoring an ACTIVE couple (another tab) succeeds and changes
     * nothing.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CoupleStatusResponse restore(long me, Instant now) {
        return switch (couples.restore(me, now)) {
            case RestoreOutcome.Restored restored -> {
                notifications.notify(
                        restored.couple().partnerId(),
                        NotificationType.COUPLE_RESTORED,
                        BreakupTexts.restored(nameOf(me)),
                        now);
                yield active();
            }
            case RestoreOutcome.AlreadyActive _ -> active();
            case RestoreOutcome.NotInitiator _ -> throw new BusinessException(ErrorCode.RESTORE_NOT_ALLOWED);
            case RestoreOutcome.WindowClosed _ ->
                throw new BusinessException(
                        ErrorCode.RESTORE_WINDOW_CLOSED, BreakupTexts.windowClosed(window.pauseDuration()));
        };
    }

    private PauseResponse pauseOf(CoupleSnapshot couple, Instant now) {
        Instant restoreUntil = window.restoreUntil(couple.pausedAt());
        long remainingMs = Math.max(0, Duration.between(now, restoreUntil).toMillis());
        return new PauseResponse(couple.pausedByMe(), couple.pausedAt(), restoreUntil, remainingMs);
    }

    private CoupleStatusResponse paused(CoupleSnapshot couple, Instant now) {
        return new CoupleStatusResponse(CoupleState.PAUSED, pauseOf(couple, now));
    }

    private static CoupleStatusResponse active() {
        return new CoupleStatusResponse(CoupleState.ACTIVE, null);
    }

    private String nameOf(long userId) {
        return users.displayNames(List.of(userId)).get(userId);
    }
}
