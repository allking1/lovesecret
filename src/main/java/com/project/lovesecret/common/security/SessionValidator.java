package com.project.lovesecret.common.security;

/**
 * Decides whether a session's principal is still valid. Declared here and implemented by the
 * {@code auth} module, which owns the {@code users} table, so {@code common} does not depend on it.
 */
public interface SessionValidator {

    /** {@code false} when the user no longer exists or changed their password after this session began. */
    boolean isStillValid(AuthenticatedUser user);
}
