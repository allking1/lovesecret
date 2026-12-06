package com.project.lovesecret.secret.entity;

/** SPEC 4.4: the life of a {@link Secret}. */
public enum SecretStatus {
    /** Only the author knows it exists (BR-SC-1). */
    PRIVATE,
    /** Has a price; the partner sees the title and the price, never the content (BR-SC-2). */
    SEALED,
    /** The partner spent the stars; the content is frozen (BR-SC-7, BR-SC-10). */
    OPENED
}
