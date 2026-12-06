package com.project.lovesecret.notification.api;

/**
 * Kinds of notification (SPEC BR-NT-3). Stored as text without a CHECK constraint, so a new kind is only a new
 * constant here (DATA-MODEL §3.15). Slice 9 adds the rest of the table.
 */
public enum NotificationType {
    /** A milestone of an event is 3 or 1 days away (BR-EV-7). */
    EVENT_REMINDER,
    /** The partner gave the person stars (BR-SG-6). */
    STAR_GIFT_RECEIVED,
    /** The partner changed the price of a SEALED Secret the person can see (BR-SC-4). */
    SECRET_PRICE_CHANGED,
    /** The partner opened one of the person's Secrets (BR-SC-9). */
    SECRET_OPENED
}
