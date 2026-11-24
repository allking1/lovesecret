package com.project.lovesecret.common.quota;

import java.time.LocalDate;
import java.util.Objects;

/**
 * One counter: a user, a kind of limit and a calendar day in Asia/Ho_Chi_Minh.
 *
 * @param date "today" of the business timezone, e.g. {@code LocalDate.ofInstant(now, clock.getZone())}
 */
public record QuotaKey(long userId, QuotaType type, LocalDate date) {

    public QuotaKey {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(date, "date");
    }
}
