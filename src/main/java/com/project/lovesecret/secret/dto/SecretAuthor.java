package com.project.lovesecret.secret.dto;

/** {@code GET /api/secrets?author=…}: the caller's own Secrets, or the partner's ones the caller may see. */
public enum SecretAuthor {
    ME,
    PARTNER
}
