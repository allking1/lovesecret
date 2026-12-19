package com.project.lovesecret.auth.api;

/**
 * Where and to whom an e-mail goes (SPEC §7.4). Only the notification module reads it, to send event reminders
 * (BR-NT-2); never shown to the partner (BR-PR-14).
 *
 * @param email the stored address, already trimmed and lower-case (BR-AC-3)
 */
public record EmailRecipient(String email, String displayName) {

    /** No address or name in logs or exception messages. */
    @Override
    public String toString() {
        return "EmailRecipient[***]";
    }
}
