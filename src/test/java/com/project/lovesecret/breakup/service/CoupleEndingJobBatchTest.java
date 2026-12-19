package com.project.lovesecret.breakup.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestBreakup;
import com.project.lovesecret.support.TestPairing;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The ENDED job reads overdue couples in batches of {@link CoupleEndingJob#BATCH_SIZE} (SPEC §7.3). In this package
 * so the test follows the real batch size: with one couple more than a batch, the run must page past the first
 * batch, record every overdue couple once, and stop.
 */
@IntegrationTest
class CoupleEndingJobBatchTest {

    @Autowired
    CoupleEndingJob job;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Test
    void BR_BR_4_BR_BR_7_moreOverdueCouplesThanOneBatch_allEndedOnce_runStops() {
        Instant pausedAt = clock.instant();
        int overdueCount = CoupleEndingJob.BATCH_SIZE + 1;
        List<Long> overdue = new ArrayList<>();
        for (int i = 0; i < overdueCount; i++) {
            overdue.add(pausedCouple(pausedAt));
        }
        Instant deadline = pausedAt.plus(TestBreakup.PAUSE);
        long stillPaused = pausedCouple(deadline.minus(Duration.ofMinutes(1))); // paused later: not over yet
        clock.setInstant(deadline);

        int ended = job.endOverdue();

        assertThat(ended).isEqualTo(overdueCount);
        assertThat(overdue)
                .allSatisfy(id -> assertThat(TestBreakup.coupleStatus(jdbc, id)).isEqualTo("ENDED"));
        assertThat(TestBreakup.coupleStatus(jdbc, stillPaused)).isEqualTo("PAUSED");
        assertThat(TestBreakup.archiveCount(jdbc)).isEqualTo(2 * overdueCount);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM (SELECT owner_id FROM archive GROUP BY owner_id HAVING COUNT(*) > 1) t",
                        Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE type = 'COUPLE_ENDED'", Integer.class))
                .isEqualTo(2 * overdueCount);

        assertThat(job.endOverdue()).isZero(); // SPEC §7.3: running again records nothing twice
        assertThat(TestBreakup.archiveCount(jdbc)).isEqualTo(2 * overdueCount);
    }

    private long pausedCouple(Instant pausedAt) {
        long a = TestPairing.insertUser(jdbc, "An", pausedAt);
        long b = TestPairing.insertUser(jdbc, "Bình", pausedAt);
        long coupleId = TestPairing.insertCouple(jdbc, a, b, pausedAt);
        TestPairing.pause(jdbc, coupleId, a, pausedAt);
        return coupleId;
    }
}
