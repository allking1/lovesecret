package com.project.lovesecret.auth.repository;

/** The columns of {@code users} that pairing decisions read, as just read from the database. */
public interface PairingRow {

    Long getId();

    String getDisplayName();

    String getPairCode();

    Boolean getAcceptPairRequests();

    Long getCurrentCoupleId();
}
