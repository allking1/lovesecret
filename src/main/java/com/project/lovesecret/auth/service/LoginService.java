package com.project.lovesecret.auth.service;

import com.project.lovesecret.auth.AuthProperties;
import com.project.lovesecret.auth.entity.User;
import com.project.lovesecret.auth.repository.UserRepository;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.common.validation.Emails;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Checks e-mail + password and applies the lockout rule (SPEC BR-AC-1, BR-AC-5). */
@Service
public class LoginService {

    private final UserRepository users;
    private final PasswordHasher passwordHasher;
    private final AuthProperties properties;
    private final Clock clock;

    public LoginService(UserRepository users, PasswordHasher passwordHasher, AuthProperties properties, Clock clock) {
        this.users = users;
        this.passwordHasher = passwordHasher;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * One transaction whose first statement locks the user row ({@code SELECT … FOR UPDATE}):
     * parallel attempts on the same account queue up, so every failure is counted (DATA-MODEL §3.16).
     * READ COMMITTED avoids a gap lock when the e-mail does not exist. Returns a result instead of
     * throwing so that a failed attempt is committed, not rolled back.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public LoginOutcome attempt(String rawEmail, String rawPassword) {
        Instant now = DatabaseTime.now(clock);
        Optional<User> found = users.findByEmailForUpdate(Emails.normalize(rawEmail));
        if (found.isEmpty()) {
            passwordHasher.spendComparisonTime();
            return new LoginOutcome.BadCredentials();
        }
        User user = found.orElseThrow();
        if (user.isLoginLocked(now)) {
            return new LoginOutcome.Locked(Duration.between(now, user.getLockedUntil()));
        }
        if (passwordHasher.matches(rawPassword, user.getPasswordHash())) {
            user.recordSuccessfulLogin();
            return new LoginOutcome.Success(SignedInUser.of(user));
        }
        boolean locked = user.recordFailedLogin(now, properties.maxFailedLogins(), properties.lockoutDuration());
        return locked
                ? new LoginOutcome.Locked(Duration.between(now, user.getLockedUntil()))
                : new LoginOutcome.BadCredentials();
    }
}
