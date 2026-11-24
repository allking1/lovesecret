package com.project.lovesecret.auth.service;

import java.time.Duration;

/** Result of a password change; a wrong current password must be committed as a failure (BR-AC-4/5). */
public sealed interface PasswordChangeOutcome {

    /** @param credentialsVersion the new version, to keep the caller's own session valid */
    record Changed(int credentialsVersion) implements PasswordChangeOutcome {}

    record WrongCurrentPassword() implements PasswordChangeOutcome {}

    record Locked(Duration remaining) implements PasswordChangeOutcome {}
}
