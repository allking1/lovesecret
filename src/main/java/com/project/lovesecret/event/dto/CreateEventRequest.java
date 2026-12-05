package com.project.lovesecret.event.dto;

import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;
import com.project.lovesecret.event.entity.EventCountType;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/**
 * {@code POST /api/events} (BR-EV-2). The origin's range (01/01/1900 to today, BR-EV-8) depends on the clock, so
 * the service checks it.
 */
public record CreateEventRequest(
        @BoundedText(TextLimit.EVENT_NAME) String name,

        @NotNull(message = EventRequests.ORIGIN_DATE_MISSING)
        LocalDate originDate,

        @NotNull(message = EventRequests.COUNT_TYPE_MISSING) EventCountType countType) {}
