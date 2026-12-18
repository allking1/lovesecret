package com.project.lovesecret.pairing.dto;

import com.project.lovesecret.pairing.entity.CoupleStatus;
import java.time.LocalDate;

/**
 * The caller's couple.
 *
 * @param startedOn first day, in Asia/Ho_Chi_Minh
 * @param dayNumber today is day N of the couple; the first day is day 1
 * @param breakup the breakup in progress while PAUSED; {@code null} while ACTIVE
 */
public record CoupleResponse(
        long id,
        PersonResponse partner,
        CoupleStatus status,
        LocalDate startedOn,
        long dayNumber,
        PauseResponse breakup) {}
