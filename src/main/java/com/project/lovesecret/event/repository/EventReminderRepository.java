package com.project.lovesecret.event.repository;

import com.project.lovesecret.event.entity.EventReminder;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reminders already sent (BR-EV-9). */
public interface EventReminderRepository extends JpaRepository<EventReminder, Long> {

    /**
     * Read after the event row is locked, at READ_COMMITTED, so a reminder sent by a parallel run is seen. Written
     * as a query: in a derived name, "…DaysBefore" would parse as the {@code Before} keyword.
     */
    @Query("""
            select count(r) > 0 from EventReminder r
            where r.eventId = :eventId and r.milestoneDate = :milestoneDate and r.daysBefore = :daysBefore
            """)
    boolean isRecorded(
            @Param("eventId") long eventId,
            @Param("milestoneDate") LocalDate milestoneDate,
            @Param("daysBefore") int daysBefore);
}
