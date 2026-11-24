package com.project.lovesecret.pairing.dto;

/** {@code POST /api/pair-requests/decline-all}: how many live requests were declined. */
public record DeclineAllResponse(int declinedCount) {}
