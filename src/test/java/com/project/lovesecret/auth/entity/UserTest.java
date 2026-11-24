package com.project.lovesecret.auth.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** SPEC BR-AC-5 lockout rule on the entity, without Spring or a database. */
class UserTest {

    private static final int MAX = 5;
    private static final Duration LOCKOUT = Duration.ofMinutes(15);
    private static final Instant NOW = Instant.parse("2026-11-17T02:00:00Z");

    private final User user = User.register("an@mail.com", "{bcrypt}hash", "An", "K7M2QX9P", NOW);

    @Test
    void BR_AC_5_fourFailuresThenSuccess_resetsTheCount() {
        for (int i = 0; i < MAX - 1; i++) {
            assertThat(user.recordFailedLogin(NOW, MAX, LOCKOUT)).isFalse();
        }
        assertThat(user.getFailedLoginCount()).isEqualTo(4);

        user.recordSuccessfulLogin();

        assertThat(user.getFailedLoginCount()).isZero();
        assertThat(user.isLoginLocked(NOW)).isFalse();
    }

    @Test
    void BR_AC_5_fifthConsecutiveFailure_locksForLockoutDuration_andRestartsTheCount() {
        for (int i = 0; i < MAX - 1; i++) {
            user.recordFailedLogin(NOW, MAX, LOCKOUT);
        }

        boolean locked = user.recordFailedLogin(NOW, MAX, LOCKOUT);

        assertThat(locked).isTrue();
        assertThat(user.getLockedUntil()).isEqualTo(NOW.plus(LOCKOUT));
        assertThat(user.getFailedLoginCount()).isZero();
        assertThat(user.isLoginLocked(NOW)).isTrue();
    }

    @Test
    void BR_AC_5_lockEndsExactlyAtLockedUntil() {
        lock();
        Instant until = NOW.plus(LOCKOUT);

        assertThat(user.isLoginLocked(until.minusNanos(1_000))).isTrue();
        assertThat(user.isLoginLocked(until)).isFalse();
        assertThat(user.isLoginLocked(until.plusNanos(1_000))).isFalse();
    }

    @Test
    void BR_AC_5_afterLockExpires_fiveMoreFailuresAreNeededToLockAgain() {
        lock();
        Instant later = NOW.plus(LOCKOUT);

        for (int i = 0; i < MAX - 1; i++) {
            assertThat(user.recordFailedLogin(later, MAX, LOCKOUT)).isFalse();
        }
        assertThat(user.recordFailedLogin(later, MAX, LOCKOUT)).isTrue();
    }

    @Test
    void BR_AC_5_lockedAccount_doesNotCountFailures() {
        lock();
        assertThatThrownBy(() -> user.recordFailedLogin(NOW, MAX, LOCKOUT)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void BR_AC_4_changePassword_bumpsCredentialsVersion() {
        int before = user.getCredentialsVersion();

        user.changePassword("{bcrypt}new");

        assertThat(user.getPasswordHash()).isEqualTo("{bcrypt}new");
        assertThat(user.getCredentialsVersion()).isEqualTo(before + 1);
    }

    private void lock() {
        for (int i = 0; i < MAX; i++) {
            user.recordFailedLogin(NOW, MAX, LOCKOUT);
        }
    }
}
