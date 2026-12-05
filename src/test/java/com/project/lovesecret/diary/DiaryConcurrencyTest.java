package com.project.lovesecret.diary;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.DatabaseConstraints;
import com.project.lovesecret.diary.service.DiaryService;
import com.project.lovesecret.saved.api.SourceType;
import com.project.lovesecret.saved.service.SavedItemService;
import com.project.lovesecret.support.Concurrently;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.LockWaits;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestDiary;
import com.project.lovesecret.support.TestPairing;
import java.time.Duration;
import java.time.Instant;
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
 * Diary and saving under concurrency (SPEC §7.2): an edit right at the end of the 5 minutes, a change waiting
 * behind "Đăng ngay", a save meeting an edit, a withdrawal or a rewrite of the same page (both orders), two
 * saves at once, and a write meeting a breakup. Each forced interleaving holds one transaction open, waits until the other is blocked on a row
 * lock ({@link LockWaits}), then lets the first commit. Invariant checked on the database: a saved copy
 * always equals the original, or there is none.
 *
 * <p>The edit window is judged with the "now" read when a request arrives. To model "an edit received at
 * 4:59.999999 whose transaction reaches the row after a save received at 5:00", the clock is set to the
 * deadline for the save and one microsecond earlier for the edit before each starts.
 */
@IntegrationTest
class DiaryConcurrencyTest {

    private static final long SECONDS = 10;
    private static final Duration MICRO = Duration.ofNanos(1_000);
    private static final String ORIGINAL = "Bản gốc";
    private static final String EDITED = "Bản đã sửa";

    @Autowired
    DiaryService diary;

    @Autowired
    SavedItemService saved;

    @Autowired
    DiaryProperties properties;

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
    long entryId;
    Instant deadline;

    @BeforeEach
    void anWroteAPage() {
        an = TestPairing.insertUser(jdbc, "An", clock.instant());
        binh = TestPairing.insertUser(jdbc, "Bình", clock.instant());
        coupleId = TestPairing.insertCouple(jdbc, an, binh, clock.instant());
        entryId = TestDiary.insertEntry(jdbc, coupleId, an, ORIGINAL, clock.instant());
        deadline = clock.instant().plus(properties.editWindow());
    }

    // --- §7.2 "Sửa đúng lúc hết 5 phút": decided by the time the request arrived ---

    @Test
    void BR_DI_3_editReceivedBeforeDeadline_stillSucceedsAfterWaitingPastIt() throws Exception {
        clock.setInstant(deadline.minus(MICRO));
        Holder rowLock = hold(
                () -> jdbc.queryForObject("SELECT id FROM diary_entry WHERE id = ? FOR UPDATE", Long.class, entryId));

        CompletableFuture<String> edit =
                CompletableFuture.supplyAsync(() -> outcome(() -> diary.edit(an, entryId, EDITED)));
        LockWaits.awaitWaiting(mysql, 1);
        clock.setInstant(deadline.plusSeconds(1)); // the edit got its "now" before it blocked
        rowLock.release();

        assertThat(edit.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("OK");
        assertThat(TestDiary.contentOf(jdbc, entryId)).isEqualTo(EDITED);
    }

    @Test
    void BR_DI_3_editReceivedAtDeadline_refused() {
        clock.setInstant(deadline);

        assertThat(outcome(() -> diary.edit(an, entryId, EDITED))).isEqualTo("DIARY_EDIT_WINDOW_CLOSED");
        assertThat(TestDiary.contentOf(jdbc, entryId)).isEqualTo(ORIGINAL);
    }

    // --- §7.2 "Sửa / thu hồi / viết lại nhận trước lúc bấm đăng ngay nhưng chờ khóa sau nó" ---

    @Test
    void BR_DI_3_editReceivedBeforePublishNow_waitingBehindIt_refused() throws Exception {
        assertThat(waitBehindPublishNow(() -> diary.edit(an, entryId, EDITED)))
                .isEqualTo("DIARY_EDIT_WINDOW_CLOSED: Bạn đã bấm Đăng ngay cho trang này nên nó đã hiện cho người"
                        + " kia đọc và không thể sửa nữa.");
        assertThat(TestDiary.contentOf(jdbc, entryId)).isEqualTo(ORIGINAL);
    }

    @Test
    void BR_DI_3_redraftReceivedBeforePublishNow_waitingBehindIt_refused() throws Exception {
        assertThat(waitBehindPublishNow(() -> diary.redraft(an, entryId)))
                .isEqualTo("DIARY_EDIT_WINDOW_CLOSED: Bạn đã bấm Đăng ngay cho trang này nên nó đã hiện cho người"
                        + " kia đọc và không thể viết lại nữa.");
        assertThat(TestDiary.publishAtOf(jdbc, entryId)).isNotNull();
    }

    @Test
    void BR_DI_3_withdrawReceivedBeforePublishNow_waitingBehindIt_refused() throws Exception {
        assertThat(waitBehindPublishNow(() -> diary.withdraw(an, entryId)))
                .isEqualTo("DIARY_EDIT_WINDOW_CLOSED: Bạn đã bấm Đăng ngay cho trang này nên nó đã hiện cho người"
                        + " kia đọc và không thể thu hồi nữa.");
        assertThat(TestDiary.entryCount(jdbc)).isEqualTo(1);
    }

    // --- §7.2 "Lưu đúng lúc người viết sửa / thu hồi / viết lại trang vừa hết 5 phút" ---

    /** The edit holds the row first: the save waits, then copies the edited text. */
    @Test
    void BR_SV_1_editFirst_saveWaits_copiesEditedText() throws Exception {
        clock.setInstant(deadline.minus(MICRO));
        Holder edit = holdReadCommitted(() -> diary.edit(an, entryId, EDITED));

        clock.setInstant(deadline);
        CompletableFuture<String> save = saveAsync();
        LockWaits.awaitWaiting(mysql, 1);
        edit.release();

        assertThat(save.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("OK");
        assertThat(TestDiary.contentOf(jdbc, entryId)).isEqualTo(EDITED);
        assertThat(savedCopies()).containsExactly(EDITED);
    }

    /** The save holds the row first: the edit waits, then finds the copy and is refused. */
    @Test
    void BR_SV_1_saveFirst_editWaits_refused() throws Exception {
        clock.setInstant(deadline);
        Holder save = hold(() -> saved.save(binh, SourceType.DIARY_ENTRY, entryId));

        clock.setInstant(deadline.minus(MICRO));
        CompletableFuture<String> edit =
                CompletableFuture.supplyAsync(() -> refusal(() -> diary.edit(an, entryId, EDITED)));
        LockWaits.awaitWaiting(mysql, 1);
        save.release();

        // BR-DI-3: said as it is, not "past 5 minutes" (the edit arrived inside the window).
        assertThat(edit.get(SECONDS, TimeUnit.SECONDS))
                .isEqualTo("DIARY_EDIT_WINDOW_CLOSED: Người kia vừa lưu trang nhật ký này nên bạn không thể sửa"
                        + " nó nữa. Trang được giữ đúng như lúc người kia lưu.");
        assertThat(TestDiary.contentOf(jdbc, entryId)).isEqualTo(ORIGINAL);
        assertThat(savedCopies()).containsExactly(ORIGINAL);
    }

    /** The withdrawal holds the row first: the save waits, then finds the page gone. */
    @Test
    void BR_SV_1_withdrawFirst_saveWaits_404() throws Exception {
        clock.setInstant(deadline.minus(MICRO));
        Holder withdraw = holdReadCommitted(() -> {
            diary.withdraw(an, entryId);
            return null;
        });

        clock.setInstant(deadline);
        CompletableFuture<String> save = saveAsync();
        LockWaits.awaitWaiting(mysql, 1);
        withdraw.release();

        assertThat(save.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("NOT_FOUND");
        assertThat(TestDiary.entryCount(jdbc)).isZero();
        assertThat(savedCopies()).isEmpty();
    }

    /** The save holds the row first: the withdrawal waits, then finds the copy and is refused. */
    @Test
    void BR_SV_1_saveFirst_withdrawWaits_refused() throws Exception {
        clock.setInstant(deadline);
        Holder save = hold(() -> saved.save(binh, SourceType.DIARY_ENTRY, entryId));

        clock.setInstant(deadline.minus(MICRO));
        CompletableFuture<String> withdraw =
                CompletableFuture.supplyAsync(() -> refusal(() -> diary.withdraw(an, entryId)));
        LockWaits.awaitWaiting(mysql, 1);
        save.release();

        assertThat(withdraw.get(SECONDS, TimeUnit.SECONDS))
                .isEqualTo("DIARY_EDIT_WINDOW_CLOSED: Người kia vừa lưu trang nhật ký này nên bạn không thể thu hồi"
                        + " nó nữa. Trang được giữ đúng như lúc người kia lưu.");
        assertThat(TestDiary.contentOf(jdbc, entryId)).isEqualTo(ORIGINAL);
        assertThat(savedCopies()).containsExactly(ORIGINAL);
    }

    /** The rewrite holds the row first: the save waits, then finds a DRAFT page, which it cannot see. */
    @Test
    void BR_SV_1_redraftFirst_saveWaits_404() throws Exception {
        clock.setInstant(deadline.minus(MICRO));
        Holder redraft = holdReadCommitted(() -> diary.redraft(an, entryId));

        clock.setInstant(deadline);
        CompletableFuture<String> save = saveAsync();
        LockWaits.awaitWaiting(mysql, 1);
        redraft.release();

        assertThat(save.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("NOT_FOUND");
        assertThat(TestDiary.publishAtOf(jdbc, entryId)).isNull();
        assertThat(savedCopies()).isEmpty();
    }

    /** The save holds the row first: the rewrite waits, then finds the copy and is refused. */
    @Test
    void BR_SV_1_saveFirst_redraftWaits_refused() throws Exception {
        clock.setInstant(deadline);
        Holder save = hold(() -> saved.save(binh, SourceType.DIARY_ENTRY, entryId));

        clock.setInstant(deadline.minus(MICRO));
        CompletableFuture<String> redraft =
                CompletableFuture.supplyAsync(() -> refusal(() -> diary.redraft(an, entryId)));
        LockWaits.awaitWaiting(mysql, 1);
        save.release();

        assertThat(redraft.get(SECONDS, TimeUnit.SECONDS))
                .isEqualTo("DIARY_EDIT_WINDOW_CLOSED: Người kia vừa lưu trang nhật ký này nên bạn không thể viết lại"
                        + " nó nữa. Trang được giữ đúng như lúc người kia lưu.");
        assertThat(TestDiary.publishAtOf(jdbc, entryId)).isEqualTo(deadline);
        assertThat(savedCopies()).containsExactly(ORIGINAL);
    }

    // --- BR-SV-2: two saves at once ---

    @RepeatedTest(5)
    void BR_SV_2_twoSavesAtOnce_oneCopy() throws Exception {
        clock.setInstant(deadline);

        List<String> outcomes =
                Concurrently.repeat(2, () -> outcome(() -> saved.save(binh, SourceType.DIARY_ENTRY, entryId)));

        assertThat(outcomes).containsExactlyInAnyOrder("OK", "ALREADY_SAVED");
        assertThat(savedCopies()).containsExactly(ORIGINAL);
    }

    // --- §7.2 "Một thao tác ghi … đúng lúc người kia bấm chia tay" ---

    @Test
    void BR_BR_2_writeWaitingOnBreakup_refusedCouplePaused() throws Exception {
        Holder breakup = hold(this::pauseIfActive);

        CompletableFuture<String> write = CompletableFuture.supplyAsync(() -> outcome(() -> diary.write(an, "Muộn")));
        LockWaits.awaitWaiting(mysql, 1);
        breakup.release();

        assertThat(write.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("COUPLE_PAUSED");
        assertThat(TestDiary.entryCount(jdbc)).isEqualTo(1);
    }

    /** BR-BR-2: "Lưu nháp" from the composer is a write like any other. */
    @Test
    void BR_BR_2_saveDraftWaitingOnBreakup_refusedCouplePaused() throws Exception {
        Holder breakup = hold(this::pauseIfActive);

        CompletableFuture<String> draft =
                CompletableFuture.supplyAsync(() -> outcome(() -> diary.saveDraft(an, "Muộn")));
        LockWaits.awaitWaiting(mysql, 1);
        breakup.release();

        assertThat(draft.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("COUPLE_PAUSED");
        assertThat(TestDiary.entryCount(jdbc)).isEqualTo(1);
    }

    @Test
    void BR_BR_2_breakupWaitingOnWrite_writeCompletesFirst() throws Exception {
        Holder write = hold(() -> diary.write(an, "Kịp lúc"));

        CompletableFuture<Integer> breakup =
                CompletableFuture.supplyAsync(() -> transactions.execute(s -> pauseIfActive()));
        LockWaits.awaitWaiting(mysql, 1);
        write.release();

        assertThat(breakup.get(SECONDS, TimeUnit.SECONDS)).isEqualTo(1);
        assertThat(TestDiary.entryCount(jdbc)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT status FROM couple WHERE id = ?", String.class, coupleId))
                .isEqualTo("PAUSED");
    }

    /** BR-BR-2: an edit or withdrawal of a page still EDITABLE, waiting behind the breakup, sees PAUSED. */
    @Test
    void BR_BR_2_editAndWithdrawWaitingOnBreakup_refusedCouplePaused() throws Exception {
        Holder breakup = hold(this::pauseIfActive);

        CompletableFuture<String> edit =
                CompletableFuture.supplyAsync(() -> outcome(() -> diary.edit(an, entryId, EDITED)));
        CompletableFuture<String> withdraw =
                CompletableFuture.supplyAsync(() -> outcome(() -> diary.withdraw(an, entryId)));
        LockWaits.awaitWaiting(mysql, 2);
        breakup.release();

        assertThat(edit.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("COUPLE_PAUSED");
        assertThat(withdraw.get(SECONDS, TimeUnit.SECONDS)).isEqualTo("COUPLE_PAUSED");
        assertThat(TestDiary.contentOf(jdbc, entryId)).isEqualTo(ORIGINAL);
    }

    // --- helpers ---

    /**
     * "Đăng ngay" one minute after writing holds the row; {@code change}, received one microsecond earlier,
     * waits behind it and runs once it commits. Returns the outcome of {@code change}.
     */
    private String waitBehindPublishNow(Runnable change) throws Exception {
        Instant pressed = clock.instant().plus(Duration.ofMinutes(1));
        clock.setInstant(pressed);
        Holder publish = holdReadCommitted(() -> diary.publish(an, entryId));

        clock.setInstant(pressed.minus(MICRO)); // received before the button, by its own clock
        CompletableFuture<String> waiting = CompletableFuture.supplyAsync(() -> refusal(change));
        LockWaits.awaitWaiting(mysql, 1);
        publish.release();

        String outcome = waiting.get(SECONDS, TimeUnit.SECONDS);
        assertThat(TestDiary.publishAtOf(jdbc, entryId)).isEqualTo(pressed);
        return outcome;
    }

    private CompletableFuture<String> saveAsync() {
        return CompletableFuture.supplyAsync(() -> outcome(() -> saved.save(binh, SourceType.DIARY_ENTRY, entryId)));
    }

    private List<String> savedCopies() {
        return jdbc.queryForList("SELECT content FROM saved_item WHERE source_id = ?", String.class, entryId);
    }

    /** The breakup of slice 10: a conditional UPDATE on the couple row (DATA-MODEL §5). */
    private int pauseIfActive() {
        return jdbc.update(
                "UPDATE couple SET status = 'PAUSED', paused_at = ?, paused_by_id = ? WHERE id = ? AND status = 'ACTIVE'",
                TestPairing.utc(clock.instant()),
                binh,
                coupleId);
    }

    /** Runs {@code action} in a transaction that stays open (holding its locks) until released. */
    private Holder hold(Supplier<?> action) throws Exception {
        return hold(transactions, action);
    }

    /** Same at READ_COMMITTED, the isolation edit and withdraw declare (a joined transaction keeps the outer one's). */
    private Holder holdReadCommitted(Supplier<?> action) throws Exception {
        TransactionTemplate readCommitted = new TransactionTemplate(transactionManager);
        readCommitted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return hold(readCommitted, action);
    }

    private static Holder hold(TransactionTemplate template, Supplier<?> action) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> transaction = CompletableFuture.runAsync(() -> template.executeWithoutResult(s -> {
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

    /** "CODE: message" of the business error {@code action} must raise. */
    private static String refusal(Runnable action) {
        try {
            action.run();
            return "OK";
        } catch (BusinessException refused) {
            return refused.errorCode().name() + ": " + refused.getMessage();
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
