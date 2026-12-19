package com.project.lovesecret.auth.service;

import com.project.lovesecret.auth.AuthProperties;
import com.project.lovesecret.auth.dto.UserResponse;
import com.project.lovesecret.auth.entity.User;
import com.project.lovesecret.auth.repository.RememberMeTokenRepository;
import com.project.lovesecret.auth.repository.UserRepository;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.common.validation.Texts;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** The signed-in user's own account (SPEC BR-AC-4). */
@Service
public class AccountService {

    static final String NOTHING_TO_UPDATE = "Cần gửi ít nhất một thông tin để cập nhật.";

    private final UserRepository users;
    private final RememberMeTokenRepository rememberMeTokens;
    private final PasswordHasher passwordHasher;
    private final AuthProperties properties;
    private final Clock clock;

    public AccountService(
            UserRepository users,
            RememberMeTokenRepository rememberMeTokens,
            PasswordHasher passwordHasher,
            AuthProperties properties,
            Clock clock) {
        this.users = users;
        this.rememberMeTokens = rememberMeTokens;
        this.passwordHasher = passwordHasher;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public UserResponse get(long userId) {
        return UserResponse.from(load(userId));
    }

    /**
     * Partial update: display name (BR-AC-4) and/or the "receive pair requests" switch (BR-PR-13);
     * {@code null} leaves a field unchanged. Locks the row first: committing the entity rewrites every
     * column, including the lockout counter and the pair code.
     */
    @Transactional
    public UserResponse updateProfile(long userId, String displayName, Boolean acceptPairRequests) {
        if (displayName == null && acceptPairRequests == null) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, NOTHING_TO_UPDATE);
        }
        User user = users.findByIdForUpdate(userId).orElseThrow(AccountService::notFound);
        if (displayName != null) {
            user.changeDisplayName(Texts.normalize(displayName));
        }
        if (acceptPairRequests != null) {
            user.allowPairRequests(acceptPairRequests);
        }
        return UserResponse.from(user);
    }

    /**
     * BR-AC-4. Locked row first (two tabs changing at once: the second then reads the new hash). A wrong
     * current password counts toward the lockout and must be committed, hence the result type. On
     * success every other remember-me browser is forgotten and the version bump ends other sessions.
     *
     * @param keepSeries remember-me series of the calling browser, kept signed in; {@code null} if none
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PasswordChangeOutcome changePassword(
            long userId, String currentPassword, String newPassword, String keepSeries) {
        if (PasswordHasher.sameText(currentPassword, newPassword)) {
            throw BusinessException.onField(
                    ErrorCode.VALIDATION_ERROR, "newPassword", "Mật khẩu mới phải khác mật khẩu hiện tại.");
        }
        // Hash before taking the row lock: BCrypt is slow, and the lock blocks logins of this account.
        String newHash = passwordHasher.hash(newPassword);
        Instant now = DatabaseTime.now(clock);
        User user = users.findByIdForUpdate(userId).orElseThrow(AccountService::notFound);
        if (user.isLoginLocked(now)) {
            return new PasswordChangeOutcome.Locked(Duration.between(now, user.getLockedUntil()));
        }
        if (!passwordHasher.matches(currentPassword, user.getPasswordHash())) {
            boolean locked = user.recordFailedLogin(now, properties.maxFailedLogins(), properties.lockoutDuration());
            return locked
                    ? new PasswordChangeOutcome.Locked(Duration.between(now, user.getLockedUntil()))
                    : new PasswordChangeOutcome.WrongCurrentPassword();
        }
        user.recordSuccessfulLogin();
        user.changePassword(newHash);
        if (keepSeries == null) {
            rememberMeTokens.deleteAllOfUser(userId);
        } else {
            rememberMeTokens.deleteAllOfUserExcept(userId, keepSeries);
        }
        return new PasswordChangeOutcome.Changed(user.getCredentialsVersion());
    }

    /** Whether a session created with {@code credentialsVersion} is still valid (checked on every request). */
    @Transactional(readOnly = true)
    public boolean isCurrentVersion(long userId, int credentialsVersion) {
        return users.findCredentialsVersion(userId)
                .filter(current -> current == credentialsVersion)
                .isPresent();
    }

    private User load(long userId) {
        return users.findById(userId).orElseThrow(AccountService::notFound);
    }

    /** A valid session always has its user (accounts cannot be deleted); treat a gap like any unknown id. */
    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND);
    }
}
