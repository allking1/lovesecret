package com.project.lovesecret.pairing.service;

import com.project.lovesecret.common.time.DatabaseTime;
import com.project.lovesecret.pairing.PairProperties;
import com.project.lovesecret.pairing.repository.PairRequestRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Records EXPIRED for overdue requests (SPEC BR-PR-8, §7.3). It only writes down what every API
 * already derives from {@code created_at}, so running late never breaks a rule. Each request is its
 * own small transaction with the {@code created_at <= cutoff} condition, the exact opposite of the
 * condition people's actions use, so a request accepted at the deadline has one outcome only.
 * Running twice changes nothing more (idempotent). Notifications for expired requests come in slice 9.
 */
@Service
public class PairRequestExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(PairRequestExpiryJob.class);

    /** Rows read per query: bounds memory, not a business number. */
    static final int BATCH_SIZE = 100;

    private final PairRequestRepository requests;
    private final PairProperties properties;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public PairRequestExpiryJob(
            PairRequestRepository requests, PairProperties properties, TransactionTemplate transactions, Clock clock) {
        this.requests = requests;
        this.properties = properties;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Scheduled(
            fixedDelayString = "${pair.request.expiry-check-interval}",
            initialDelayString = "${pair.request.expiry-check-interval}")
    void scheduledRun() {
        int expired = expireOverdue();
        if (expired > 0) {
            log.info("Recorded {} overdue pair requests as EXPIRED", expired);
        }
    }

    /** @return how many requests this run recorded as EXPIRED */
    public int expireOverdue() {
        Instant now = DatabaseTime.now(clock);
        Instant cutoff = now.minus(properties.request().ttl());
        int expired = 0;
        List<Long> ids;
        do {
            ids = requests.findOverduePendingIds(cutoff, Limit.of(BATCH_SIZE));
            for (long id : ids) {
                Integer changed = transactions.execute(status -> requests.expire(id, now, cutoff));
                expired += changed == null ? 0 : changed;
            }
        } while (ids.size() == BATCH_SIZE);
        return expired;
    }
}
