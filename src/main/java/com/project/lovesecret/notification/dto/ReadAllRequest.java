package com.project.lovesecret.notification.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * {@code POST /api/notifications/read-all} (BR-NT-5).
 *
 * @param upToId the largest id among the notifications on the person's screen (not simply the first one: the list
 *     is ordered by creation time, which two transactions can record in the opposite order of their ids). Only
 *     notifications up to it become read, so one arriving while they press the button is not marked read unseen
 */
public record ReadAllRequest(
        @NotNull(message = ReadAllRequest.UP_TO_ID_INVALID) @Positive(message = ReadAllRequest.UP_TO_ID_INVALID)
        Long upToId) {

    /** Missing and not positive have the same fix. Sent by the page, not typed by people. */
    static final String UP_TO_ID_INVALID =
            "Cần id lớn nhất (số nguyên dương) trong các thông báo đang hiện trên trang.";
}
