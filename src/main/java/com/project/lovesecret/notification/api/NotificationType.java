package com.project.lovesecret.notification.api;

/**
 * Kinds of notification (SPEC BR-NT-3). Stored as text without a CHECK constraint, so a new kind is only a new
 * constant here (DATA-MODEL §3.15).
 */
public enum NotificationType {
    /** Someone sent the person a pair request (BR-NT-3). */
    PAIR_REQUEST_RECEIVED,
    /** The receiver accepted the person's pair request (BR-PR-10). */
    PAIR_REQUEST_ACCEPTED,
    /** The receiver declined the person's pair request, alone or with "decline all" (BR-PR-9, BR-PR-3). */
    PAIR_REQUEST_DECLINED,
    /** The person's pair request expired unanswered (BR-PR-8). */
    PAIR_REQUEST_EXPIRED,
    /**
     * The person's pair request was cancelled because its receiver just paired with someone else (BR-PR-10). Never
     * sent to the two people who just paired, and never for a request its sender cancelled (BR-PR-7).
     */
    PAIR_REQUEST_CANCELLED,
    /** A milestone of an event is 3 or 1 days away (BR-EV-7). */
    EVENT_REMINDER,
    /** The partner gave the person stars (BR-SG-6). */
    STAR_GIFT_RECEIVED,
    /** The partner changed the price of a SEALED Secret the person can see (BR-SC-4). */
    SECRET_PRICE_CHANGED,
    /** The partner opened one of the person's Secrets (BR-SC-9). */
    SECRET_OPENED,
    /** The partner pressed "Chia tay": the couple is PAUSED (BR-BR-1). */
    BREAKUP_STARTED,
    /** The partner, who had pressed "Chia tay", restored the couple (BR-BR-3). */
    COUPLE_RESTORED,
    /** The couple ENDED; told to both, with an archive left to each (BR-BR-8). */
    COUPLE_ENDED
}
