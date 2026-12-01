package com.project.lovesecret.status.dto;

import java.time.Instant;

/** One Status: only its text and times, nothing about who or which couple (SPEC §7.1). */
public record StatusResponse(String content, Instant setAt, Instant expiresAt) {}
