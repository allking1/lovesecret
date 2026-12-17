package com.project.lovesecret.pairing.repository;

/**
 * Who sent and who received a request, read without loading the entity: enough to resolve it with a conditional
 * update and then notify the right person (BR-NT-3). Sender and receiver never change, so a copy read before the
 * update is still right after it.
 */
public record PairRequestParties(long id, long senderId, long receiverId) {}
