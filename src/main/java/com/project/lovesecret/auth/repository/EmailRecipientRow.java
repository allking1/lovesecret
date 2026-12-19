package com.project.lovesecret.auth.repository;

/** A user's address and name, for e-mails (SPEC §7.4). */
public interface EmailRecipientRow {

    String getEmail();

    String getDisplayName();
}
