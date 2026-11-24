package com.project.lovesecret.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;

/**
 * An account (SPEC 5.1). The login-lockout rule BR-AC-5 lives here, next to the counters it changes,
 * so it is tested without Spring ({@code UserTest}).
 *
 * <p>Every transaction that changes a user must load it with {@code findByIdForUpdate} /
 * {@code findByEmailForUpdate} first: Hibernate writes back every column on commit, so two
 * transactions editing different columns of the same row would otherwise undo each other.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 50)
    private String displayName;

    @Column(name = "pair_code", nullable = false, length = 8, columnDefinition = "char(8)")
    private String pairCode;

    /** BR-PR-13: "receive pair requests" switch, on for new accounts. */
    @Column(name = "accept_pair_requests", nullable = false)
    private boolean acceptPairRequests;

    @Column(name = "failed_login_count", nullable = false)
    private int failedLoginCount;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "credentials_version", nullable = false)
    private int credentialsVersion;

    /**
     * Read-only here: written only by the conditional {@code UPDATE … AND current_couple_id IS NULL}
     * of the pairing slice, so saving this entity can never write back a stale value (DATA-MODEL §3.1).
     */
    @Column(name = "current_couple_id", insertable = false, updatable = false)
    private Long currentCoupleId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected User() {
        // for JPA
    }

    private User(String email, String passwordHash, String displayName, String pairCode, Instant createdAt) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.pairCode = pairCode;
        this.acceptPairRequests = true;
        this.createdAt = createdAt;
    }

    /** A new account (BR-AC-1, BR-AC-2). All values are already normalized by the caller. */
    public static User register(String email, String passwordHash, String displayName, String pairCode, Instant now) {
        return new User(email, passwordHash, displayName, pairCode, now);
    }

    /** BR-AC-5: locked while {@code lockedUntil > now}; exactly at {@code lockedUntil} it is open again. */
    public boolean isLoginLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /**
     * BR-AC-5: count one more consecutive failure; the {@code maxFailures}-th locks the account for
     * {@code lockout} and starts the count again from zero. Must not be called while locked.
     *
     * @return {@code true} when this failure locked the account
     */
    public boolean recordFailedLogin(Instant now, int maxFailures, Duration lockout) {
        if (isLoginLocked(now)) {
            throw new IllegalStateException("A locked account does not count failures");
        }
        failedLoginCount++;
        if (failedLoginCount < maxFailures) {
            return false;
        }
        failedLoginCount = 0;
        lockedUntil = now.plus(lockout);
        return true;
    }

    /** BR-AC-5: a successful login resets the count. */
    public void recordSuccessfulLogin() {
        failedLoginCount = 0;
        lockedUntil = null;
    }

    public void changeDisplayName(String displayName) {
        this.displayName = displayName;
    }

    /** BR-AC-4: new password; bumping the version ends every other session on its next request. */
    public void changePassword(String passwordHash) {
        this.passwordHash = passwordHash;
        this.credentialsVersion++;
    }

    /** BR-PC-2: the old code stops working at once; pending requests are linked to users, not codes. */
    public void changePairCode(String pairCode) {
        this.pairCode = pairCode;
    }

    /** BR-PR-13: off makes every new request to this code fail; pending ones are not affected. */
    public void allowPairRequests(boolean allow) {
        this.acceptPairRequests = allow;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getPairCode() {
        return pairCode;
    }

    public boolean isAcceptingPairRequests() {
        return acceptPairRequests;
    }

    public Long getCurrentCoupleId() {
        return currentCoupleId;
    }

    public int getFailedLoginCount() {
        return failedLoginCount;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public int getCredentialsVersion() {
        return credentialsVersion;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
