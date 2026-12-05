package com.project.lovesecret.event.dto;

import com.project.lovesecret.common.validation.BoundedText;
import com.project.lovesecret.common.validation.TextLimit;
import com.project.lovesecret.event.entity.EventCountType;
import java.time.LocalDate;

/**
 * {@code PATCH /api/events/{id}} (BR-EV-2): a missing (or {@code null}) field stays as it is; a blank name is
 * still a mistake.
 */
public record UpdateEventRequest(
        @BoundedText(value = TextLimit.EVENT_NAME, omittable = true)
        String name,

        LocalDate originDate,
        EventCountType countType) {}
