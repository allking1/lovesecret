package com.project.lovesecret.breakup.service;

import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.pairing.api.CoupleLifecycleApi;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Records ENDED for couples whose PAUSED time ran out (SPEC BR-BR-4, §7.3). It only writes down what every API
 * already derives from {@code paused_at}, so running late never breaks a rule. One transaction per couple (a failure
 * stays with that couple); a couple restored or ended meanwhile is skipped by the scenario's own condition, so
 * running twice creates no second archive or notification.
 */
@Service
public class CoupleEndingJob {

    private static final Logger log = LoggerFactory.getLogger(CoupleEndingJob.class);

    /** Rows read per query: bounds memory, not a business number. */
    static final int BATCH_SIZE = 100;

    private final CoupleLifecycleApi couples;
    private final CoupleEndingService ending;
    private final Clock clock;

    public CoupleEndingJob(CoupleLifecycleApi couples, CoupleEndingService ending, Clock clock) {
        this.couples = couples;
        this.ending = ending;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${breakup.end-check-interval}", initialDelayString = "${breakup.end-check-interval}")
    void scheduledRun() {
        int ended = endOverdue();
        if (ended > 0) {
            log.info("Recorded {} overdue couples as ENDED", ended);
        }
    }

    /** @return how many couples this run recorded as ENDED */
    public int endOverdue() {
        Instant startedAt = DatabaseTime.now(clock);
        int ended = 0;
        long afterId = 0;
        List<Long> overdue;
        do {
            overdue = couples.overdueCoupleIds(startedAt, afterId, BATCH_SIZE);
            for (long coupleId : overdue) {
                ended += endOne(coupleId, DatabaseTime.now(clock)) ? 1 : 0; // each couple's own "now"
            }
            if (!overdue.isEmpty()) {
                afterId = overdue.getLast(); // by id, so a couple that keeps failing never stops the run
            }
        } while (overdue.size() == BATCH_SIZE);
        return ended;
    }

    /**
     * One couple, isolated from the others: its transaction rolled back, nothing of it was written, and the next run
     * tries again. Every API already treats the couple as ENDED (derived), so the users are not blocked meanwhile.
     */
    private boolean endOne(long coupleId, Instant now) {
        try {
            return ending.end(coupleId, now);
        } catch (TransientDataAccessException lockProblem) {
            log.warn("Could not record ENDED for couple {} in this run: {}", coupleId, lockProblem.toString());
            return false;
        } catch (RuntimeException bug) {
            // Not swallowed: logged as an error for a person to fix. Rethrowing would stop the job for every other
            // overdue couple on every run.
            log.error("Recording ENDED failed for couple {}", coupleId, bug);
            return false;
        }
    }
}
