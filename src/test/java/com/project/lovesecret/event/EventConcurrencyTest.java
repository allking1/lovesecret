package com.project.lovesecret.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.event.dto.CreateEventRequest;
import com.project.lovesecret.event.entity.EventCountType;
import com.project.lovesecret.event.service.EventService;
import com.project.lovesecret.support.Concurrently;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestEvents;
import com.project.lovesecret.support.TestPairing;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * SPEC §7.2 "Tạo sự kiện thứ 100 ở hai tab": with 99 events, two creations at once. Without the lock on the
 * owner's {@code users} row both would count 99 and both insert (101 events, BR-EV-8 broken).
 */
@IntegrationTest
class EventConcurrencyTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 17);

    @Autowired
    EventService events;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    long an;
    long coupleId;

    @BeforeEach
    void couple() {
        an = TestPairing.insertUser(jdbc, "An", clock.instant());
        long binh = TestPairing.insertUser(jdbc, "Bình", clock.instant());
        coupleId = TestPairing.insertCouple(jdbc, an, binh, clock.instant());
    }

    @RepeatedTest(5)
    void BR_EV_8_twoCreationsAtNinetyNine_exactlyHundred() throws Exception {
        for (int i = 0; i < 99; i++) {
            TestEvents.insertEvent(jdbc, coupleId, an, "Sự kiện " + i, TODAY, "DAY", clock.instant());
        }
        CreateEventRequest request = new CreateEventRequest("Tab", TODAY, EventCountType.DAY);

        List<String> outcomes = Concurrently.repeat(2, () -> outcome(() -> events.create(an, request)));

        assertThat(outcomes).containsExactlyInAnyOrder("OK", "EVENT_LIMIT_REACHED");
        assertThat(TestEvents.eventCount(jdbc)).isEqualTo(100);
    }

    private static String outcome(Runnable action) {
        try {
            action.run();
            return "OK";
        } catch (BusinessException refused) {
            return refused.errorCode().name();
        }
    }
}
