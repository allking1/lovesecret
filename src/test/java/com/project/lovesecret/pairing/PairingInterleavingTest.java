package com.project.lovesecret.pairing;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.pairing.service.PairRequestService;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.LockWaits;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestPairing;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;

/**
 * SPEC §7.2 cases whose dangerous order random timing almost never produces, forced step by step: a
 * "holder" transaction locks a users row and changes something, the send under test reads before that
 * commits and then blocks on a lock the holder keeps (the users row itself, or the foreign-key check
 * of its daily-count insert), and only then does the holder commit. Without the re-checks under
 * lock these tests fail.
 */
@IntegrationTest
class PairingInterleavingTest {

    private static final long SECONDS = 10;

    @Autowired
    PairRequestService requests;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    MySQLContainer mysql;

    /** §7.2: B's code changes after A's send looked it up: the old code must not work (BR-PR-5). */
    @Test
    void BR_PR_5_codeChangedAfterLookup_oldCodeIsRejected() throws Exception {
        long a = TestPairing.insertUser(jdbc, "A", clock.instant());
        long b = TestPairing.insertUser(jdbc, "B", clock.instant());
        String oldCode = TestPairing.pairCodeOf(jdbc, b);

        String outcome = sendWhileHolding(
                b,
                () -> jdbc.update("UPDATE users SET pair_code = ? WHERE id = ?", TestPairing.unusedCode(), b),
                a,
                oldCode);

        assertThat(outcome).isEqualTo("PAIR_REQUEST_REJECTED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pair_request", Integer.class))
                .isZero();
    }

    /**
     * BR-PR-5: a request reaches A between A's first check and the locked step. A existing code and an
     * unknown code must get the same answer, or the difference reveals which codes exist.
     */
    @Test
    void BR_PR_5_requestArrivesDuringSend_sameAnswerForExistingAndUnknownCodes() throws Exception {
        long b = TestPairing.insertUser(jdbc, "B", clock.instant());
        String existing = TestPairing.pairCodeOf(jdbc, b);

        String withExisting = requestArrivesWhileSending(existing);
        String withUnknown = requestArrivesWhileSending(TestPairing.unusedCode());

        assertThat(withExisting).isEqualTo("INCOMING_PAIR_REQUESTS_PENDING");
        assertThat(withUnknown).isEqualTo(withExisting);
    }

    private String requestArrivesWhileSending(String code) throws Exception {
        long a = TestPairing.insertUser(jdbc, "A", clock.instant());
        long c = TestPairing.insertUser(jdbc, "C", clock.instant());
        return sendWhileHolding(a, () -> TestPairing.insertPendingRequest(jdbc, c, a, clock.instant()), a, code);
    }

    /**
     * Holder: lock {@code lockedUser}'s row, run {@code change}, wait. Meanwhile {@code sender} sends with
     * {@code code} until it blocks on that lock; then the holder commits and the send finishes.
     *
     * @return "OK" or the business error code of the send
     */
    private String sendWhileHolding(long lockedUser, Runnable change, long sender, String code) throws Exception {
        CountDownLatch changed = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> transactions.executeWithoutResult(s -> {
            jdbc.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, lockedUser);
            change.run();
            changed.countDown();
            await(release);
        }));
        assertThat(changed.await(SECONDS, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<String> send = CompletableFuture.supplyAsync(() -> {
            try {
                requests.send(sender, code);
                return "OK";
            } catch (BusinessException refused) {
                return refused.errorCode().name();
            }
        });
        try {
            LockWaits.awaitWaiting(mysql, 1);
        } finally {
            release.countDown();
        }
        holder.get(SECONDS, TimeUnit.SECONDS);
        return send.get(SECONDS, TimeUnit.SECONDS);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("holder was never released");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}
