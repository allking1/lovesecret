package com.project.lovesecret.breakup;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.breakup.service.BreakupService;
import com.project.lovesecret.breakup.service.CoupleEndingJob;
import com.project.lovesecret.breakup.service.CoupleEndingService;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.pairing.dto.CoupleResponse;
import com.project.lovesecret.pairing.dto.PairRequestResponse;
import com.project.lovesecret.pairing.service.PairRequestService;
import com.project.lovesecret.saved.api.SourceType;
import com.project.lovesecret.saved.service.SavedItemService;
import com.project.lovesecret.support.Concurrently;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.LockWaits;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestBreakup;
import com.project.lovesecret.support.TestDiary;
import com.project.lovesecret.support.TestNotifications;
import com.project.lovesecret.support.TestPairing;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;

/**
 * The breakup under concurrency (SPEC §7.2): a restore at the deadline against the ENDED scenario, two people
 * pressing "Chia tay" at once, a save meeting {@code PAUSED → ENDED}, the scenario run twice at once. Services are
 * called directly, each in its own thread and transaction, with explicit instants where two "nows" must differ.
 * A write meeting the breakup is covered by the concurrency tests of each feature, which call the real breakup.
 */
@IntegrationTest
class BreakupConcurrencyTest {

    private static final long SECONDS = 10;

    @Autowired
    BreakupService breakups;

    @Autowired
    CoupleEndingService ending;

    @Autowired
    CoupleEndingJob job;

    @Autowired
    PairRequestService pairing;

    @Autowired
    SavedItemService saved;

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
    Instant pausedAt;
    Instant deadline;

    @BeforeEach
    void couple() {
        an = TestPairing.insertUser(jdbc, "An", clock.instant());
        binh = TestPairing.insertUser(jdbc, "Bình", clock.instant());
        coupleId = TestPairing.insertCouple(jdbc, an, binh, clock.instant());
        pausedAt = clock.instant().plus(Duration.ofHours(1));
        deadline = pausedAt.plus(TestBreakup.PAUSE);
    }

    /**
     * §7.2 "Khôi phục đúng lúc hết 3 ngày": the restore's "now" is 1 µs before the deadline, the job's is the
     * deadline, so each one alone would succeed. Whichever locks the couple row first wins; the other changes nothing.
     */
    @RepeatedTest(5)
    void BR_BR_3_restoreAtTheDeadlineAgainstTheJob_oneOutcomeOnly() throws Exception {
        breakups.pause(an, pausedAt);
        clock.setInstant(deadline.minus(1, ChronoUnit.MICROS));

        List<String> outcomes = Concurrently.run(
                () -> outcome(() -> breakups.restore(an).status().name()),
                () -> ending.end(coupleId, deadline) ? "ENDED" : "NOT_ENDED");

        String status = TestBreakup.coupleStatus(jdbc, coupleId);
        if (status.equals("ACTIVE")) {
            assertThat(outcomes).containsExactly("ACTIVE", "NOT_ENDED");
            assertThat(TestBreakup.archiveCount(jdbc)).isZero();
            assertThat(TestBreakup.currentCoupleOf(jdbc, an)).isEqualTo(coupleId);
        } else {
            assertThat(status).isEqualTo("ENDED");
            assertThat(outcomes).containsExactly("NOT_IN_COUPLE", "ENDED");
            assertThat(TestBreakup.archiveCount(jdbc)).isEqualTo(2);
            assertThat(TestBreakup.currentCoupleOf(jdbc, an)).isNull();
        }
    }

    /** §7.2 "Hai người cùng bấm chia tay": one PAUSED, one person recorded, one notification. */
    @RepeatedTest(5)
    void BR_BR_2_bothPressAtOnce_pausedOnceByOnePerson() throws Exception {
        List<String> outcomes = Concurrently.run(
                () -> outcome(() -> breakups.pause(an, pausedAt).status().name()),
                () -> outcome(() -> breakups.pause(binh, pausedAt).status().name()));

        assertThat(outcomes).containsExactlyInAnyOrder("PAUSED", "COUPLE_PAUSED");
        long winner = outcomes.get(0).equals("PAUSED") ? an : binh;
        long other = winner == an ? binh : an;
        assertThat(jdbc.queryForObject("SELECT paused_by_id FROM couple WHERE id = ?", Long.class, coupleId))
                .isEqualTo(winner);
        assertThat(TestNotifications.typesOf(jdbc, other)).containsExactly("BREAKUP_STARTED");
        assertThat(TestNotifications.typesOf(jdbc, winner)).isEmpty();
    }

    /**
     * §7.2 "Lưu đúng lúc PAUSED → ENDED", first order: the save holds the couple row (shared) when the scenario
     * starts, so the scenario waits for it and the saved copy is in the archive.
     */
    @Test
    void BR_BR_4_saveCommittedWhileEndingWaits_isInTheArchive() throws Exception {
        long entryId = binhsPublishedEntry();
        breakups.pause(an, pausedAt);
        clock.setInstant(deadline.minus(1, ChronoUnit.MICROS));
        CountDownLatch savedIt = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> save = CompletableFuture.runAsync(() -> transactions.executeWithoutResult(s -> {
            saved.save(an, SourceType.DIARY_ENTRY, entryId); // joins this transaction: its lock stays until release
            savedIt.countDown();
            await(release);
        }));
        assertThat(savedIt.await(SECONDS, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Boolean> end = CompletableFuture.supplyAsync(() -> ending.end(coupleId, deadline));
        try {
            LockWaits.awaitWaiting(mysql, 1);
        } finally {
            release.countDown();
        }
        save.get(SECONDS, TimeUnit.SECONDS);

        assertThat(end.get(SECONDS, TimeUnit.SECONDS)).isTrue();
        assertThat(TestBreakup.itemsOf(jdbc, coupleId, an)).containsExactly("DIARY_ENTRY/SAVED/PUBLISHED/Của Bình");
    }

    /**
     * Same, other order: the scenario holds the couple row (exclusive) when the save arrives. The scenario is held
     * open on Bình's users row, which it locks last; the save waits on the couple row, then finds ENDED and is
     * refused, and nothing half-saved is left.
     */
    @Test
    void BR_BR_4_saveWaitingOnEnding_refused() throws Exception {
        long entryId = binhsPublishedEntry();
        breakups.pause(an, pausedAt);
        clock.setInstant(deadline.minus(1, ChronoUnit.MICROS));
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> transactions.executeWithoutResult(s -> {
            jdbc.queryForList("SELECT id FROM users WHERE id = ? FOR UPDATE", binh);
            held.countDown();
            await(release);
        }));
        assertThat(held.await(SECONDS, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Boolean> end = CompletableFuture.supplyAsync(() -> ending.end(coupleId, deadline));
        CompletableFuture<String> save;
        try {
            LockWaits.awaitWaiting(mysql, 1); // the scenario has the couple row and waits on Bình's row
            save = CompletableFuture.supplyAsync(() -> outcome(() -> {
                saved.save(an, SourceType.DIARY_ENTRY, entryId);
                return "OK";
            }));
            LockWaits.awaitWaiting(mysql, 2); // the save waits on the couple row
        } finally {
            release.countDown();
        }
        holder.get(SECONDS, TimeUnit.SECONDS);

        assertThat(end.get(SECONDS, TimeUnit.SECONDS)).isTrue();
        assertThat(save.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("NOT_IN_COUPLE");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM saved_item", Integer.class))
                .isZero();
        assertThat(TestBreakup.itemsOf(jdbc, coupleId, an)).isEmpty();
    }

    /** §7.3: the job and a late recording at the same moment: one archive each, one notification each. */
    @RepeatedTest(3)
    void BR_BR_7_endingTwiceAtOnce_oneArchivePerPerson() throws Exception {
        breakups.pause(an, pausedAt);

        List<Boolean> ended =
                Concurrently.run(() -> ending.end(coupleId, deadline), () -> ending.end(coupleId, deadline));

        assertThat(ended).containsExactlyInAnyOrder(true, false);
        assertThat(TestBreakup.archiveCount(jdbc)).isEqualTo(2);
        assertThat(TestNotifications.typesOf(jdbc, an)).containsOnlyOnce("COUPLE_ENDED");
        assertThat(TestNotifications.typesOf(jdbc, binh)).containsOnlyOnce("COUPLE_ENDED");
    }

    /**
     * BR-BR-6 under concurrency: Bình's couple is past its PAUSED time but not recorded yet, and Bình sends a
     * request to a new person exactly while the job records ENDED. Both record ENDED for the same couple; the
     * conditional update lets one win and the other change nothing. The send then succeeds, and accepting it leaves
     * Bình in exactly one couple, the new one. (Accepting cannot meet a late ENDED: a pending request is only ever
     * between two people without a couple, BR-PR-1, BR-PR-4, BR-PR-10.)
     */
    @RepeatedTest(5)
    void BR_BR_6_sendWhileTheJobRecordsEnded_oneArchiveEach_thenOneNewCouple() throws Exception {
        breakups.pause(an, pausedAt);
        clock.setInstant(deadline.plus(1, ChronoUnit.MINUTES));
        long cuong = TestPairing.insertUser(jdbc, "Cường", clock.instant());
        String cuongsCode = TestPairing.pairCodeOf(jdbc, cuong);

        List<Object> results = Concurrently.run(job::endOverdue, () -> pairing.send(binh, cuongsCode));

        assertThat((Integer) results.get(0)).isBetween(0, 1);
        PairRequestResponse request = (PairRequestResponse) results.get(1);
        assertThat(request.status().name()).isEqualTo("PENDING");
        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("ENDED");
        assertThat(TestBreakup.archiveCount(jdbc)).isEqualTo(2);
        assertThat(TestNotifications.typesOf(jdbc, an)).containsOnlyOnce("COUPLE_ENDED");
        assertThat(TestNotifications.typesOf(jdbc, binh)).containsOnlyOnce("COUPLE_ENDED");

        CoupleResponse newCouple = pairing.accept(cuong, request.id());

        assertThat(newCouple.status().name()).isEqualTo("ACTIVE");
        long newCoupleId = TestBreakup.currentCoupleOf(jdbc, binh);
        assertThat(newCoupleId).isNotEqualTo(coupleId);
        assertThat(TestBreakup.currentCoupleOf(jdbc, cuong)).isEqualTo(newCoupleId);
        assertThat(TestBreakup.currentCoupleOf(jdbc, an)).isNull();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM couple WHERE status IN ('ACTIVE', 'PAUSED') AND ? IN (user1_id, user2_id)",
                        Integer.class,
                        binh))
                .isEqualTo(1);
    }

    private long binhsPublishedEntry() {
        return TestDiary.insertEntry(jdbc, coupleId, binh, "Của Bình", clock.instant());
    }

    private static String outcome(Supplier<String> action) {
        try {
            return action.get();
        } catch (BusinessException refused) {
            return refused.errorCode().name();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("holder was never released");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
