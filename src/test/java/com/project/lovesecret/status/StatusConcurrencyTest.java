package com.project.lovesecret.status;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.status.service.StatusService;
import com.project.lovesecret.support.Concurrently;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.LockWaits;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestPairing;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;

/**
 * Status under concurrency: two first writes of one person (BR-ST-3), and a write meeting the breakup
 * of the couple (SPEC §7.2, "Một thao tác ghi … đúng lúc người kia bấm chia tay"). The breakup itself is
 * slice 10; here it is the same conditional UPDATE it will run.
 */
@IntegrationTest
class StatusConcurrencyTest {

    private static final long SECONDS = 10;

    @Autowired
    StatusService statuses;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    MySQLContainer mysql;

    long an;
    long binh;
    long coupleId;

    @BeforeEach
    void couple() {
        an = TestPairing.insertUser(jdbc, "An", clock.instant());
        binh = TestPairing.insertUser(jdbc, "Bình", clock.instant());
        coupleId = TestPairing.insertCouple(jdbc, an, binh, clock.instant());
    }

    /** BR-ST-3: two tabs set the first Status at once: both succeed, one row (no duplicate-key 500). */
    @RepeatedTest(5)
    void BR_ST_3_twoFirstWritesAtOnce_oneRow() throws Exception {
        List<String> saved = Concurrently.run(
                () -> statuses.set(an, "Tab một").content(),
                () -> statuses.set(an, "Tab hai").content());

        assertThat(saved).containsExactly("Tab một", "Tab hai");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM status", Integer.class))
                .isEqualTo(1);
        assertThat(storedContent()).isIn("Tab một", "Tab hai");
    }

    /**
     * §7.2: the breakup commits while the write waits. The write read nothing before the lock, so it
     * must see PAUSED and refuse. A plain read before writing would have seen ACTIVE and slipped through.
     */
    @Test
    void BR_BR_2_writeWaitingOnBreakup_refusedCouplePaused() throws Exception {
        CountDownLatch paused = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> breakup = CompletableFuture.runAsync(() -> transactions.executeWithoutResult(s -> {
            pauseIfActive();
            paused.countDown();
            await(release);
        }));
        assertThat(paused.await(SECONDS, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<String> write = CompletableFuture.supplyAsync(() -> outcome(() -> statuses.set(an, "Muộn")));
        try {
            LockWaits.awaitWaiting(mysql, 1);
        } finally {
            release.countDown();
        }
        breakup.get(SECONDS, TimeUnit.SECONDS);

        assertThat(write.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("COUPLE_PAUSED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM status", Integer.class))
                .isZero();
    }

    /** §7.2, other order: the write holds the couple first, so the breakup waits and the write lands before it. */
    @Test
    void BR_BR_2_breakupWaitingOnWrite_writeCompletesFirst() throws Exception {
        CountDownLatch written = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> write = CompletableFuture.runAsync(() -> transactions.executeWithoutResult(s -> {
            statuses.set(an, "Kịp lúc"); // joins this transaction, so its locks stay until release
            written.countDown();
            await(release);
        }));
        assertThat(written.await(SECONDS, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Integer> breakup =
                CompletableFuture.supplyAsync(() -> transactions.execute(s -> pauseIfActive()));
        try {
            LockWaits.awaitWaiting(mysql, 1);
        } finally {
            release.countDown();
        }
        write.get(SECONDS, TimeUnit.SECONDS);

        assertThat(breakup.get(SECONDS, TimeUnit.SECONDS)).isEqualTo(1);
        assertThat(storedContent()).isEqualTo("Kịp lúc");
        assertThat(jdbc.queryForObject("SELECT status FROM couple WHERE id = ?", String.class, coupleId))
                .isEqualTo("PAUSED");
    }

    /** The breakup of slice 10: a conditional UPDATE on the couple row (DATA-MODEL §5). */
    private int pauseIfActive() {
        return jdbc.update(
                "UPDATE couple SET status = 'PAUSED', paused_at = ?, paused_by_id = ? WHERE id = ? AND status = 'ACTIVE'",
                TestPairing.utc(clock.instant()),
                binh,
                coupleId);
    }

    private String storedContent() {
        return jdbc.queryForObject("SELECT content FROM status WHERE user_id = ?", String.class, an);
    }

    private static String outcome(Runnable action) {
        try {
            action.run();
            return "OK";
        } catch (BusinessException refused) {
            return refused.errorCode().name();
        }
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
