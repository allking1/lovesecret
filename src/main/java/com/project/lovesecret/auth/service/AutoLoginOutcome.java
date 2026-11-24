package com.project.lovesecret.auth.service;

/**
 * Result of signing a browser in from its remember-me cookie. A result instead of an exception
 * because the theft branch deletes tokens and must be committed.
 */
public sealed interface AutoLoginOutcome {

    /** @param newCookieValue the rotated cookie to send back, or {@code null} to keep the browser's current one */
    record SignedIn(long userId, int credentialsVersion, String newCookieValue) implements AutoLoginOutcome {}

    /** Unknown, expired or malformed: clear the cookie, nothing else happens. */
    record Rejected() implements AutoLoginOutcome {}

    /** An old token was used again after the grace period: every session of the user was revoked. */
    record TheftDetected() implements AutoLoginOutcome {}
}
