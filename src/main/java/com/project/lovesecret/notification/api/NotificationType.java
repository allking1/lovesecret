package com.project.lovesecret.notification.api;

/**
 * Kinds of notification (SPEC BR-NT-3). Stored as text without a CHECK constraint, so a new kind is only a new
 * constant here (DATA-MODEL §3.15). Which kinds are also e-mailed is decided here and nowhere else (BR-NT-2).
 */
public enum NotificationType {
    /** Someone sent the person a pair request (BR-NT-3). */
    PAIR_REQUEST_RECEIVED(Delivery.WEB),
    /** The receiver accepted the person's pair request (BR-PR-10). */
    PAIR_REQUEST_ACCEPTED(Delivery.WEB),
    /** The receiver declined the person's pair request, alone or with "decline all" (BR-PR-9, BR-PR-3). */
    PAIR_REQUEST_DECLINED(Delivery.WEB),
    /** The person's pair request expired unanswered (BR-PR-8). */
    PAIR_REQUEST_EXPIRED(Delivery.WEB),
    /**
     * The person's pair request was cancelled because its receiver just paired with someone else (BR-PR-10). Never
     * sent to the two people who just paired, and never for a request its sender cancelled (BR-PR-7).
     */
    PAIR_REQUEST_CANCELLED(Delivery.WEB),
    /** A milestone of an event is 3 or 1 days away (BR-EV-7). */
    EVENT_REMINDER(Delivery.WEB_AND_EMAIL),
    /** The partner gave the person stars (BR-SG-6). */
    STAR_GIFT_RECEIVED(Delivery.WEB),
    /** The partner changed the price of a SEALED Secret the person can see (BR-SC-4). */
    SECRET_PRICE_CHANGED(Delivery.WEB),
    /** The partner opened one of the person's Secrets (BR-SC-9). */
    SECRET_OPENED(Delivery.WEB),
    /** The partner pressed "Chia tay": the couple is PAUSED (BR-BR-1). */
    BREAKUP_STARTED(Delivery.WEB),
    /** The partner, who had pressed "Chia tay", restored the couple (BR-BR-3). */
    COUPLE_RESTORED(Delivery.WEB),
    /** The couple ENDED; told to both, with an archive left to each (BR-BR-8). */
    COUPLE_ENDED(Delivery.WEB);

    /** Where a kind of notification reaches the person. Every notification shows in the web app (BR-NT-1). */
    enum Delivery {
        WEB,
        /** Also e-mailed, once its transaction has committed (BR-NT-2, SPEC §7.4). */
        WEB_AND_EMAIL
    }

    private final Delivery delivery;

    NotificationType(Delivery delivery) {
        this.delivery = delivery;
    }

    /** BR-NT-2: only event reminders are sent by e-mail too. */
    public boolean isEmailed() {
        return delivery == Delivery.WEB_AND_EMAIL;
    }
}
