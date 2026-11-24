package com.project.lovesecret.auth.repository;

/** A user's current display name, for lists that show other people by name only (BR-PR-14). */
public interface DisplayNameRow {

    Long getId();

    String getDisplayName();
}
