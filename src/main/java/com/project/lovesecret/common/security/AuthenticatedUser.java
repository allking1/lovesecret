package com.project.lovesecret.common.security;

import java.io.Serial;
import java.io.Serializable;

/**
 * Who is calling: the principal kept in the session. Controllers receive it with
 * {@code @AuthenticationPrincipal AuthenticatedUser me}.
 *
 * <p>Only the id is kept, never the display name or e-mail, so a renamed user is never shown stale
 * data. {@code credentialsVersion} is the value read when the session was created; a password change
 * increments it in the database, and {@link SessionValidationFilter} then drops every session still
 * carrying the old value (SPEC BR-AC-4).
 */
public record AuthenticatedUser(long id, int credentialsVersion) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
}
