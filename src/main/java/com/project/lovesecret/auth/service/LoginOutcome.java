package com.project.lovesecret.auth.service;

import java.time.Duration;

/**
 * Result of a login attempt. A result instead of an exception because a failed attempt must still be
 * <b>committed</b> (it counts towards the lockout, BR-AC-5): an exception would roll that back.
 */
public sealed interface LoginOutcome {

    record Success(SignedInUser user) implements LoginOutcome {}

    /** Wrong password or no such e-mail: deliberately the same answer. */
    record BadCredentials() implements LoginOutcome {}

    record Locked(Duration remaining) implements LoginOutcome {}
}
