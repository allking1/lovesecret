package com.project.lovesecret.secret;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.DatabaseConstraints;
import com.project.lovesecret.saved.api.SourceType;
import com.project.lovesecret.saved.service.SavedItemService;
import com.project.lovesecret.secret.service.SecretService;
import com.project.lovesecret.star.dto.GiveStarsRequest;
import com.project.lovesecret.star.service.StarGiftService;
import com.project.lovesecret.support.Concurrently;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.LockWaits;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestSaved;
import com.project.lovesecret.support.TestSecrets;
import com.project.lovesecret.support.TestStars;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.mysql.MySQLContainer;

/**
 * Secrets under concurrency (SPEC §7.2): opening twice, two Secrets on a balance enough for one, opening right when
 * the author changes the price, withdraws, edits or deletes (both orders), saving right when the author deletes
 * (§7.2 supplement), opening while stars arrive, and opening meeting a breakup. Each forced interleaving holds one
 * transaction open, waits until the other is blocked on a row lock ({@link LockWaits}), then lets the first commit.
 * Invariants checked on the database: stars are spent exactly when the Secret ends OPENED, never twice, and the
 * balance never goes below 0.
 *
 * <p>An wrote the Secret (SEALED at 5 stars); Bình opens it with a wallet of 20.
 */
@IntegrationTest
class SecretConcurrencyTest {

    private static final long SECONDS = 10;
    private static final int PRICE = 5;
    private static final String CONTENT = "Bản gốc";

    @Autowired
    SecretService secrets;

    @Autowired
    SavedItemService saved;

    @Autowired
    StarGiftService stars;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    MySQLContainer mysql;

    long an;
    long binh;
    long coupleId;
    long secretId;

    @BeforeEach
    void anSealedASecret() {
        an = TestPairing.insertUser(jdbc, "An", clock.instant());
        binh = TestPairing.insertUser(jdbc, "Bình", clock.instant());
        coupleId = TestPairing.insertCouple(jdbc, an, binh, clock.instant());
        secretId = TestSecrets.insert(jdbc, coupleId, an, "Tiêu đề", CONTENT, "SEALED", PRICE, clock.instant());
        TestSecrets.fillWallet(jdbc, coupleId, binh, 20);
    }

    // --- §7.2 "Bấm mở hai lần liên tiếp" ---

    @RepeatedTest(5)
    void BR_SC_7_openTwiceAtOnce_spendsOnce() throws Exception {
        List<String> outcomes = Concurrently.repeat(2, () -> outcome(() -> secrets.open(binh, secretId, PRICE)));

        // The second waited for the row, found it OPENED and answered with it (SPEC §10).
        assertThat(outcomes).containsExactly("OK", "OK");
        assertThat(TestStars.walletOf(jdbc, coupleId, binh)).containsExactly(15, 20);
        assertThat(TestSecrets.statusOf(jdbc, secretId)).isEqualTo("OPENED");
        assertThat(notificationCount()).isEqualTo(1);
    }

    // --- §7.2 "Mở hai Bí mật cùng lúc với số dư chỉ đủ một" ---

    @RepeatedTest(5)
    void BR_SC_6_twoSecretsAtOnce_balanceForOne_onlyOneOpens() throws Exception {
        TestSecrets.fillWallet(jdbc, coupleId, binh, PRICE);
        long other = TestSecrets.insert(jdbc, coupleId, an, "Khác", CONTENT, "SEALED", PRICE, clock.instant());

        List<String> outcomes = Concurrently.run(
                () -> refusal(() -> secrets.open(binh, secretId, PRICE)),
                () -> refusal(() -> secrets.open(binh, other, PRICE)));

        // The two queue on the wallet row; the second reads the balance the first left (READ_COMMITTED).
        assertThat(outcomes)
                .containsExactlyInAnyOrder(
                        "OK", "NOT_ENOUGH_STARS: Bạn có 0 sao, cần thêm 5 sao nữa để mở Bí mật này.");
        assertThat(TestStars.walletOf(jdbc, coupleId, binh)).containsExactly(0, PRICE);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM secret WHERE status = 'OPENED'", Integer.class))
                .isEqualTo(1);
    }

    /** A gift arriving while the reader opens: different first locks, the same wallet row; neither waits forever. */
    @RepeatedTest(5)
    void BR_SC_7_openWhileReceivingStars_bothSucceed_noStarLost() throws Exception {
        TestSecrets.fillWallet(jdbc, coupleId, binh, PRICE);

        List<String> outcomes = Concurrently.run(
                () -> outcome(() -> secrets.open(binh, secretId, PRICE)),
                () -> outcome(() -> stars.give(an, new GiveStarsRequest(3, "Thêm sao"))));

        assertThat(outcomes).containsExactly("OK", "OK");
        assertThat(TestStars.walletOf(jdbc, coupleId, binh)).containsExactly(3, PRICE + 3);
    }

    // --- §7.2 "Mở đúng lúc người viết đổi giá / rút lại / xóa" ---

    @Test
    void BR_SC_8_priceChangeFirst_openWaits_refusedWithNewPrice() throws Exception {
        Holder change = hold(() -> secrets.setPrice(an, secretId, 7));

        CompletableFuture<String> open = openAsync();
        LockWaits.awaitWaiting(mysql, 1);
        change.release();

        assertThat(open.get(SECONDS, TimeUnit.SECONDS))
                .isEqualTo("SECRET_PRICE_CHANGED: Giá vừa đổi thành 7 sao. Xem lại rồi mở nhé.");
        assertNothingSpent();
        assertThat(TestSecrets.row(jdbc, secretId))
                .containsEntry("status", "SEALED")
                .containsEntry("price", 7);
    }

    @Test
    void BR_SC_10_openFirst_priceChangeWaits_refused() throws Exception {
        Holder open = hold(() -> secrets.open(binh, secretId, PRICE));

        CompletableFuture<String> change =
                CompletableFuture.supplyAsync(() -> refusal(() -> secrets.setPrice(an, secretId, 7)));
        LockWaits.awaitWaiting(mysql, 1);
        open.release();

        assertThat(change.get(SECONDS, TimeUnit.SECONDS))
                .isEqualTo("SECRET_ALREADY_OPENED: Bí mật này đã được mở nên không đổi giá được nữa.");
        assertSpentOnce();
        assertThat(TestSecrets.row(jdbc, secretId)).containsEntry("price", PRICE);
    }

    @Test
    void BR_SC_8_withdrawFirst_openWaits_looksMissing() throws Exception {
        Holder withdraw = hold(() -> {
            secrets.withdraw(an, secretId);
            return null;
        });

        CompletableFuture<String> open = openAsync();
        LockWaits.awaitWaiting(mysql, 1);
        withdraw.release();

        assertThat(open.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("NOT_FOUND");
        assertNothingSpent();
        assertThat(TestSecrets.statusOf(jdbc, secretId)).isEqualTo("PRIVATE");
    }

    @Test
    void BR_SC_10_openFirst_withdrawWaits_refused() throws Exception {
        Holder open = hold(() -> secrets.open(binh, secretId, PRICE));

        CompletableFuture<String> withdraw =
                CompletableFuture.supplyAsync(() -> refusal(() -> secrets.withdraw(an, secretId)));
        LockWaits.awaitWaiting(mysql, 1);
        open.release();

        assertThat(withdraw.get(SECONDS, TimeUnit.SECONDS))
                .isEqualTo("SECRET_ALREADY_OPENED: Bí mật này đã được mở nên không rút lại được nữa.");
        assertSpentOnce();
    }

    @Test
    void BR_SC_8_deleteFirst_openWaits_looksMissing() throws Exception {
        Holder delete = hold(() -> {
            secrets.delete(an, secretId);
            return null;
        });

        CompletableFuture<String> open = openAsync();
        LockWaits.awaitWaiting(mysql, 1);
        delete.release();

        assertThat(open.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("NOT_FOUND");
        assertNothingSpent();
        assertThat(TestSecrets.count(jdbc)).isZero();
    }

    /** BR-SC-10, BR-SC-12: deleting after the opening committed is allowed; the stars spent stay spent. */
    @Test
    void BR_SC_12_openFirst_deleteWaits_deletesAfter_noRefund() throws Exception {
        Holder open = hold(() -> secrets.open(binh, secretId, PRICE));

        CompletableFuture<String> delete =
                CompletableFuture.supplyAsync(() -> outcome(() -> secrets.delete(an, secretId)));
        LockWaits.awaitWaiting(mysql, 1);
        open.release();

        assertThat(delete.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("OK");
        assertThat(TestSecrets.count(jdbc)).isZero();
        assertThat(TestStars.walletOf(jdbc, coupleId, binh)).containsExactly(15, 20);
    }

    /** BR-SC-3: an edit that got the row first is what the reader opens (only the price is protected). */
    @Test
    void BR_SC_3_editFirst_openWaits_opensEditedContent() throws Exception {
        Holder edit = hold(() -> secrets.edit(an, secretId, null, "Bản đã sửa"));

        CompletableFuture<String> open = openAsync();
        LockWaits.awaitWaiting(mysql, 1);
        edit.release();

        assertThat(open.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("OK");
        assertSpentOnce();
        assertThat(TestSecrets.row(jdbc, secretId)).containsEntry("content", "Bản đã sửa");
    }

    @Test
    void BR_SC_10_openFirst_editWaits_refused() throws Exception {
        Holder open = hold(() -> secrets.open(binh, secretId, PRICE));

        CompletableFuture<String> edit =
                CompletableFuture.supplyAsync(() -> refusal(() -> secrets.edit(an, secretId, null, "Bản đã sửa")));
        LockWaits.awaitWaiting(mysql, 1);
        open.release();

        assertThat(edit.get(SECONDS, TimeUnit.SECONDS))
                .isEqualTo("SECRET_ALREADY_OPENED: Bí mật này đã được mở nên không sửa được nữa.");
        assertThat(TestSecrets.row(jdbc, secretId)).containsEntry("content", CONTENT);
    }

    // --- §7.2 supplement "Lưu Bí mật đúng lúc người viết xóa" ---

    @Test
    void BR_SC_12_deleteFirst_saveWaits_refused_noCopy() throws Exception {
        long opened = TestSecrets.insert(jdbc, coupleId, an, "Đã mở", CONTENT, "OPENED", PRICE, clock.instant());
        Holder delete = hold(() -> {
            secrets.delete(an, opened);
            return null;
        });

        CompletableFuture<String> save =
                CompletableFuture.supplyAsync(() -> outcome(() -> saved.save(binh, SourceType.SECRET, opened)));
        LockWaits.awaitWaiting(mysql, 1);
        delete.release();

        assertThat(save.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("NOT_FOUND");
        assertThat(TestSaved.savedCount(jdbc)).isZero();
    }

    @Test
    void BR_SC_12_saveFirst_deleteWaits_copyStays() throws Exception {
        long opened = TestSecrets.insert(jdbc, coupleId, an, "Đã mở", CONTENT, "OPENED", PRICE, clock.instant());
        Holder save = hold(() -> saved.save(binh, SourceType.SECRET, opened));

        CompletableFuture<String> delete =
                CompletableFuture.supplyAsync(() -> outcome(() -> secrets.delete(an, opened)));
        LockWaits.awaitWaiting(mysql, 1);
        save.release();

        assertThat(delete.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("OK");
        assertThat(jdbc.queryForList("SELECT content FROM saved_item WHERE source_id = ?", String.class, opened))
                .containsExactly(CONTENT);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM secret WHERE id = ?", Integer.class, opened))
                .isZero();
    }

    // --- §7.2 "Một thao tác ghi (… mở Bí mật …) đúng lúc người kia bấm chia tay" ---

    @Test
    void BR_BR_2_openWaitingOnBreakup_refusedCouplePaused() throws Exception {
        Holder breakup = hold(this::pauseIfActive);

        CompletableFuture<String> open = openAsync();
        LockWaits.awaitWaiting(mysql, 1);
        breakup.release();

        assertThat(open.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("COUPLE_PAUSED");
        assertNothingSpent();
    }

    @Test
    void BR_BR_2_breakupWaitingOnOpen_openCompletesFirst() throws Exception {
        Holder open = hold(() -> secrets.open(binh, secretId, PRICE));

        CompletableFuture<Integer> breakup =
                CompletableFuture.supplyAsync(() -> transactions.execute(s -> pauseIfActive()));
        LockWaits.awaitWaiting(mysql, 1);
        open.release();

        assertThat(breakup.get(SECONDS, TimeUnit.SECONDS)).isEqualTo(1);
        assertSpentOnce();
    }

    // --- helpers ---

    private CompletableFuture<String> openAsync() {
        return CompletableFuture.supplyAsync(() -> refusal(() -> secrets.open(binh, secretId, PRICE)));
    }

    private void assertNothingSpent() {
        assertThat(TestStars.walletOf(jdbc, coupleId, binh)).containsExactly(20, 20);
        assertThat(openedNotificationCount()).isZero();
    }

    private void assertSpentOnce() {
        assertThat(TestStars.walletOf(jdbc, coupleId, binh)).containsExactly(20 - PRICE, 20);
        assertThat(TestSecrets.statusOf(jdbc, secretId)).isEqualTo("OPENED");
        assertThat(openedNotificationCount()).isEqualTo(1);
    }

    /** BR-SC-9: notifications of an opening (a price change notifies the reader too, BR-SC-4). */
    private int openedNotificationCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE type = 'SECRET_OPENED'", Integer.class);
    }

    private int notificationCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notification", Integer.class);
    }

    /** The breakup of slice 10: a conditional UPDATE on the couple row (DATA-MODEL §5). */
    private int pauseIfActive() {
        return jdbc.update(
                "UPDATE couple SET status = 'PAUSED', paused_at = ?, paused_by_id = ? WHERE id = ? AND status = 'ACTIVE'",
                TestPairing.utc(clock.instant()),
                an,
                coupleId);
    }

    /**
     * Runs {@code action} in a READ_COMMITTED transaction (the isolation the Secret changes declare; a joined
     * transaction keeps the outer one's) that stays open, holding its locks, until released.
     */
    private Holder hold(Supplier<?> action) throws Exception {
        TransactionTemplate readCommitted = new TransactionTemplate(transactionManager);
        readCommitted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        CountDownLatch done = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> transaction = CompletableFuture.runAsync(() -> readCommitted.executeWithoutResult(s -> {
            action.get();
            done.countDown();
            await(release);
        }));
        if (!done.await(SECONDS, TimeUnit.SECONDS)) {
            transaction.get(SECONDS, TimeUnit.SECONDS); // surfaces the failure of the action
            throw new IllegalStateException("holder did not run");
        }
        return new Holder(release, transaction);
    }

    /** An open transaction; {@link #release()} lets it commit and waits until it has. */
    private record Holder(CountDownLatch latch, CompletableFuture<Void> transaction) {
        void release() throws Exception {
            latch.countDown();
            transaction.get(SECONDS, TimeUnit.SECONDS);
        }
    }

    /** "OK", the business error code, or ALREADY_SAVED for the duplicate the API maps to it. */
    private static String outcome(Runnable action) {
        try {
            action.run();
            return "OK";
        } catch (BusinessException refused) {
            return refused.errorCode().name();
        } catch (DataIntegrityViolationException duplicate) {
            if (DatabaseConstraints.violates(duplicate, "uk_saved_item_owner_source")) {
                return "ALREADY_SAVED";
            }
            throw duplicate;
        }
    }

    /** "OK", "CODE: message" for a CLIENT error (whose message names the case), or the code alone. */
    private static String refusal(Runnable action) {
        try {
            action.run();
            return "OK";
        } catch (BusinessException refused) {
            String code = refused.errorCode().name();
            boolean detailed = !refused.getMessage().equals(refused.errorCode().message());
            return detailed ? code + ": " + refused.getMessage() : code;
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
