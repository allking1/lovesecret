package com.project.lovesecret.auth.service;

import com.project.lovesecret.auth.AuthProperties;
import com.project.lovesecret.auth.entity.RememberMeToken;
import com.project.lovesecret.auth.entity.User;
import com.project.lovesecret.auth.repository.RememberMeTokenRepository;
import com.project.lovesecret.auth.repository.UserRepository;
import com.project.lovesecret.common.time.DatabaseTime;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Remember me" tokens (SPEC BR-AC-6, DATA-MODEL §3.16). The cookie value is {@code series:token}:
 * the series names one browser for the token's whole life, the token changes on every use, and only
 * its SHA-256 is stored.
 */
@Service
public class RememberMeService {

    private static final Logger log = LoggerFactory.getLogger(RememberMeService.class);

    private static final int RANDOM_BYTES = 32;
    private static final char SEPARATOR = ':';
    /** 32 random bytes in unpadded base64url are 43 characters. */
    private static final Pattern PART = Pattern.compile("[A-Za-z0-9_-]{43}");

    private final RememberMeTokenRepository tokens;
    private final UserRepository users;
    private final AuthProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public RememberMeService(
            RememberMeTokenRepository tokens, UserRepository users, AuthProperties properties, Clock clock) {
        this.tokens = tokens;
        this.users = users;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * New remember-me login for this browser, unless the password changed since the caller checked it.
     *
     * <p>Login is two transactions: checking the password ({@code LoginService}) and this one. A password
     * change can commit in between and delete every token, so this transaction locks the user row
     * <b>first</b> and compares the credentials version the login read; if it moved on, no token is
     * created (DATA-MODEL §3.16). Locking {@code users} before {@code remember_me_token} is also the
     * lock order of the password change, so the two cannot deadlock.
     *
     * @return the cookie value, or empty when the password changed meanwhile
     */
    @Transactional
    public Optional<String> issue(long userId, int expectedCredentialsVersion) {
        Optional<User> user = users.findByIdForUpdate(userId);
        if (user.filter(u -> u.getCredentialsVersion() == expectedCredentialsVersion)
                .isEmpty()) {
            return Optional.empty();
        }
        Instant now = DatabaseTime.now(clock);
        tokens.deleteExpiredOfUser(userId, now); // housekeeping; expired rows are never accepted anyway
        String series = randomPart();
        String token = randomPart();
        tokens.save(RememberMeToken.issue(
                userId, series, sha256(token), now, properties.rememberMe().duration()));
        return Optional.of(series + SEPARATOR + token);
    }

    /**
     * Signs the browser in from its cookie and rotates the token.
     *
     * <ol>
     *   <li>Find which user the series belongs to (plain read), then lock that user row. From here on a
     *       password change cannot commit in the middle, and the version read is the one the new
     *       session will carry. Lock order {@code users} then token, like the password change.
     *   <li>Rotate with a conditional UPDATE. Two tabs with the same token queue on the user lock; the
     *       second one gets 0 rows, then finds its token as {@code previous_token_hash} within the grace
     *       period and is let in without rotating again.
     *   <li>An old token presented after the grace period was used by someone else first: bump the
     *       version (ends every session) and delete every token of the user.
     * </ol>
     *
     * READ COMMITTED so every read sees what other transactions committed before the lock was granted.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AutoLoginOutcome autoLogin(String cookieValue) {
        CookieParts parts = split(cookieValue).orElse(null);
        if (parts == null) {
            return new AutoLoginOutcome.Rejected();
        }
        String series = parts.series();
        Long userId =
                tokens.findBySeries(series).map(RememberMeToken::getUserId).orElse(null);
        User user = userId == null ? null : users.findByIdForUpdate(userId).orElse(null);
        if (user == null) {
            return new AutoLoginOutcome.Rejected();
        }

        String presentedHash = sha256(parts.token());
        Instant now = DatabaseTime.now(clock);
        String newToken = randomPart();
        int rotated = tokens.rotate(
                series,
                presentedHash,
                sha256(newToken),
                now,
                now.plus(properties.rememberMe().duration()));
        RememberMeToken token = tokens.findBySeries(series).orElse(null);
        if (token == null) {
            return new AutoLoginOutcome.Rejected(); // forgotten (logout) before we got the lock
        }
        int version = user.getCredentialsVersion();
        if (rotated == 1) {
            return new AutoLoginOutcome.SignedIn(userId, version, series + SEPARATOR + newToken);
        }
        if (token.isExpired(now)) {
            tokens.deleteBySeries(series);
            return new AutoLoginOutcome.Rejected();
        }
        if (token.isRecentlyReplaced(presentedHash, now, properties.rememberMe().rotationGrace())) {
            return new AutoLoginOutcome.SignedIn(userId, version, null);
        }
        users.incrementCredentialsVersion(userId);
        tokens.deleteAllOfUser(userId);
        log.warn("Reused remember-me token detected, all sessions revoked (userId={})", userId);
        return new AutoLoginOutcome.TheftDetected();
    }

    /** Forgets the browser holding {@code cookieValue} (logout, or another account signing in). */
    @Transactional
    public void forget(String cookieValue) {
        split(cookieValue).ifPresent(parts -> tokens.deleteBySeries(parts.series()));
    }

    /** Series part of a well-formed cookie value. */
    public static Optional<String> seriesOf(String cookieValue) {
        return split(cookieValue).map(CookieParts::series);
    }

    /** {@code series:token} of a well-formed cookie. */
    private record CookieParts(String series, String token) {}

    private static Optional<CookieParts> split(String cookieValue) {
        if (cookieValue == null) {
            return Optional.empty();
        }
        int separator = cookieValue.indexOf(SEPARATOR);
        if (separator < 0) {
            return Optional.empty();
        }
        String series = cookieValue.substring(0, separator);
        String token = cookieValue.substring(separator + 1);
        if (!PART.matcher(series).matches() || !PART.matcher(token).matches()) {
            return Optional.empty();
        }
        return Optional.of(new CookieParts(series, token));
    }

    private String randomPart() {
        byte[] bytes = new byte[RANDOM_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** A random 256-bit token cannot be brute-forced, so a fast hash is enough (no BCrypt needed). */
    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every Java runtime", e);
        }
    }
}
