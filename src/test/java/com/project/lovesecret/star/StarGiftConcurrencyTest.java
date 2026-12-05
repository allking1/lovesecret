package com.project.lovesecret.star;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.star.dto.GiveStarsRequest;
import com.project.lovesecret.star.repository.StarWalletRepository;
import com.project.lovesecret.star.service.StarGiftService;
import com.project.lovesecret.support.Concurrently;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.LockWaits;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestStars;
import java.util.List;
import java.util.concurrent.Callable;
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
 * SPEC §7.2 "Tặng sao vượt giới hạn ngày", the wallet upsert under concurrent gifts, and a gift meeting the breakup
 * (§7.2 "Chia tay"; the breakup itself is slice 10, here it is the same conditional UPDATE it will run). Gifts run through the
 * service, each in its own thread and transaction; assertions are on the final database state.
 */
@IntegrationTest
class StarGiftConcurrencyTest {

    private static final long SECONDS = 10;

    @Autowired
    StarGiftService stars;

    @Autowired
    StarWalletRepository wallets;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    MySQLContainer mysql;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    long an;
    long binh;
    long coupleId;

    @BeforeEach
    void couple() {
        an = TestPairing.insertUser(jdbc, "An", clock.instant());
        binh = TestPairing.insertUser(jdbc, "Bình", clock.instant());
        coupleId = TestPairing.insertCouple(jdbc, an, binh, clock.instant());
    }

    /**
     * With 4 given, two gifts of 4 at once: each fits alone (8), not both (12). Without the conditional
     * {@code UPDATE} on the giver's quota row both could read 4 and both pass.
     */
    @RepeatedTest(5)
    void BR_SG_2_twoGiftsAtOnce_neverPassTheLimit() throws Exception {
        stars.give(an, new GiveStarsRequest(4, "Trước"));
        GiveStarsRequest four = new GiveStarsRequest(4, "Cùng lúc");

        List<String> outcomes = Concurrently.repeat(2, () -> outcome(() -> stars.give(an, four)));

        // The refused gift waited for the other one's lock, then counts what is left after it (READ_COMMITTED).
        assertThat(outcomes)
                .containsExactlyInAnyOrder("OK", "STAR_DAILY_LIMIT: Hôm nay bạn chỉ còn tặng được 2 sao thôi.");
        assertThat(TestStars.starsCounted(jdbc, an)).isEqualTo(8);
        assertThat(TestStars.walletOf(jdbc, coupleId, binh)).containsExactly(8, 8);
        assertThat(TestStars.giftCount(jdbc)).isEqualTo(2);
    }

    /**
     * Two first gifts at once into a wallet that has no row yet, through the service: one inserts it, the other adds
     * to it. Gifts of one giver also queue on the giver's quota row, so the next test races the upsert alone.
     */
    @RepeatedTest(5)
    void BR_SG_3_twoFirstGiftsAtOnce_noStarLost() throws Exception {
        GiveStarsRequest one = new GiveStarsRequest(1, "Một sao");

        List<String> outcomes = Concurrently.repeat(2, () -> outcome(() -> stars.give(an, one)));

        assertThat(outcomes).containsExactly("OK", "OK");
        assertThat(TestStars.walletCount(jdbc)).isEqualTo(1);
        assertThat(TestStars.walletOf(jdbc, coupleId, binh)).containsExactly(2, 2);
    }

    /**
     * The upsert alone, in two transactions at once, on a wallet with no row yet. In the app this happens when the
     * same receiver gets two gifts counted on different days (23:59:59 and 00:00:00, two quota rows).
     */
    @RepeatedTest(5)
    void BR_SG_3_twoCreditsAtOnceOnNoRow_oneWalletNothingLost() throws Exception {
        Callable<Integer> credit = () -> transactions.execute(s -> wallets.credit(coupleId, binh, 2));

        Concurrently.repeat(2, credit);

        assertThat(TestStars.walletCount(jdbc)).isEqualTo(1);
        assertThat(TestStars.walletOf(jdbc, coupleId, binh)).containsExactly(4, 4);
    }

    /**
     * §7.2 "Chia tay": the breakup commits while the gift waits for the couple row. The gift read nothing before the
     * lock, so it sees PAUSED and writes nothing: no stars counted, no wallet, no gift.
     */
    @Test
    void BR_BR_2_giftWaitingOnBreakup_refusedCouplePaused() throws Exception {
        CountDownLatch paused = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> breakup = CompletableFuture.runAsync(() -> transactions.executeWithoutResult(s -> {
            pauseIfActive();
            paused.countDown();
            await(release);
        }));
        assertThat(paused.await(SECONDS, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<String> gift =
                CompletableFuture.supplyAsync(() -> outcome(() -> stars.give(an, new GiveStarsRequest(3, "Muộn"))));
        try {
            LockWaits.awaitWaiting(mysql, 1);
        } finally {
            release.countDown();
        }
        breakup.get(SECONDS, TimeUnit.SECONDS);

        assertThat(gift.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("COUPLE_PAUSED");
        assertThat(TestStars.giftCount(jdbc)).isZero();
        assertThat(TestStars.walletCount(jdbc)).isZero();
        assertThat(TestStars.starsCounted(jdbc, an)).isZero();
    }

    /** §7.2, other order: the gift holds the couple row first, so the breakup waits and the gift lands before it. */
    @Test
    void BR_BR_2_breakupWaitingOnGift_giftCompletesFirst() throws Exception {
        CountDownLatch given = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> gift = CompletableFuture.runAsync(() -> transactions.executeWithoutResult(s -> {
            stars.give(an, new GiveStarsRequest(3, "Kịp lúc")); // joins this transaction: locks held until release
            given.countDown();
            await(release);
        }));
        assertThat(given.await(SECONDS, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Integer> breakup =
                CompletableFuture.supplyAsync(() -> transactions.execute(s -> pauseIfActive()));
        try {
            LockWaits.awaitWaiting(mysql, 1);
        } finally {
            release.countDown();
        }
        gift.get(SECONDS, TimeUnit.SECONDS);

        assertThat(breakup.get(SECONDS, TimeUnit.SECONDS)).isEqualTo(1);
        assertThat(TestStars.walletOf(jdbc, coupleId, binh)).containsExactly(3, 3);
        assertThat(TestStars.giftCount(jdbc)).isEqualTo(1);
    }

    /** A→B and B→A at once touch different quota and wallet rows, so neither waits for nor deadlocks the other. */
    @RepeatedTest(5)
    void BR_SG_3_bothGiveToEachOtherAtOnce_bothSucceed() throws Exception {
        Callable<String> fromAn = () -> outcome(() -> stars.give(an, new GiveStarsRequest(3, "Cho Bình")));
        Callable<String> fromBinh = () -> outcome(() -> stars.give(binh, new GiveStarsRequest(2, "Cho An")));

        List<String> outcomes = Concurrently.run(fromAn, fromBinh);

        assertThat(outcomes).containsExactly("OK", "OK");
        assertThat(TestStars.walletOf(jdbc, coupleId, binh)).containsExactly(3, 3);
        assertThat(TestStars.walletOf(jdbc, coupleId, an)).containsExactly(2, 2);
        assertThat(TestStars.starsCounted(jdbc, an)).isEqualTo(3);
        assertThat(TestStars.starsCounted(jdbc, binh)).isEqualTo(2);
    }

    /** The breakup of slice 10: a conditional UPDATE on the couple row (DATA-MODEL §5). */
    private int pauseIfActive() {
        return jdbc.update(
                "UPDATE couple SET status = 'PAUSED', paused_at = ?, paused_by_id = ? WHERE id = ? AND status = 'ACTIVE'",
                TestPairing.utc(clock.instant()),
                binh,
                coupleId);
    }

    /** "OK", or the error code; a limit refusal also carries its message, which must name what is left. */
    private static String outcome(Runnable action) {
        try {
            action.run();
            return "OK";
        } catch (BusinessException refused) {
            String code = refused.errorCode().name();
            return refused.errorCode() == ErrorCode.STAR_DAILY_LIMIT ? code + ": " + refused.getMessage() : code;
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
