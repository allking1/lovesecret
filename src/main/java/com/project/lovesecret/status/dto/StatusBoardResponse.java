package com.project.lovesecret.status.dto;

import java.time.Instant;

/**
 * Both Statuses of the couple; {@code null} where there is none or it expired (BR-ST-2). A fixed pair,
 * not a list (SPEC §2). {@code now} is the server clock, so the page can show how old a Status is
 * without trusting the device clock.
 */
public record StatusBoardResponse(StatusResponse mine, StatusResponse partner, Instant now) {}
