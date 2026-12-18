package com.project.lovesecret.pairing.api;

import java.time.Instant;

/** A couple just recorded as ENDED, with what its archives need (BR-BR-4, BR-BR-7). */
public record EndedCouple(long coupleId, long user1Id, long user2Id, Instant startedAt, Instant endedAt) {

    public long partnerOf(long userId) {
        return userId == user1Id ? user2Id : user1Id;
    }
}
