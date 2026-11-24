package com.project.lovesecret.auth.api;

/**
 * What pairing may know about a user. Never the e-mail (BR-PR-14).
 *
 * @param currentCoupleId the ACTIVE/PAUSED couple, {@code null} when free to pair
 */
public record PairingProfile(
        long id, String displayName, String pairCode, boolean acceptsPairRequests, Long currentCoupleId) {

    /** BR-PR-1 / BR-PR-4: belongs to an ACTIVE or PAUSED couple. */
    public boolean isPaired() {
        return currentCoupleId != null;
    }
}
