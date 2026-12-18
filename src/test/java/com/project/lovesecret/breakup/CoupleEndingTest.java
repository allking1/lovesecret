package com.project.lovesecret.breakup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.breakup.service.CoupleEndingJob;
import com.project.lovesecret.breakup.service.CoupleEndingService;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestBreakup;
import com.project.lovesecret.support.TestDiary;
import com.project.lovesecret.support.TestEvents;
import com.project.lovesecret.support.TestNotifications;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestSaved;
import com.project.lovesecret.support.TestSecrets;
import com.project.lovesecret.support.TestStars;
import com.project.lovesecret.support.TestStatus;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/** The ENDED scenario and the archives it leaves (SPEC 5.7 BR-BR-4…8, §7.3). */
@IntegrationTest
class CoupleEndingTest {

    private static final Duration STEP = Duration.ofMinutes(1);

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    CoupleEndingJob job;

    @Autowired
    CoupleEndingService ending;

    @Autowired
    TransactionTemplate transactions;

    Browser an;
    Browser binh;
    long anId;
    long binhId;
    long coupleId;

    @BeforeEach
    void couple() throws Exception {
        TestPairing.Pair pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        an = pair.a();
        binh = pair.b();
        coupleId = pair.coupleId();
        anId = TestPairing.userId(jdbc, "an@mail.com");
        binhId = TestPairing.userId(jdbc, "binh@mail.com");
    }

    @Test
    void BR_BR_4_archiveHoldsOwnWritingInEveryStateAndSavedCopies_nothingElse() throws Exception {
        long a1 = published(an, "A1");
        step();
        TestDiary.saveDraft(mvc, an, "A2 nháp").andExpect(status().isCreated());
        step();
        long b1 = published(binh, "B1");
        TestSaved.saveEntry(mvc, an, b1);
        step();
        published(binh, "B2 không lưu");
        step();
        TestSecrets.writeId(mvc, an, "Riêng", "S riêng");
        step();
        TestSecrets.sealedId(mvc, an, "Niêm phong", "S niêm phong", 5);
        step();
        long deleted = TestSecrets.writeId(mvc, an, "Xóa", "S đã xóa");
        TestSecrets.delete(mvc, an, deleted).andExpect(status().isNoContent());
        step();
        long opened = TestSecrets.sealedId(mvc, binh, "Mở", "B mở", 3);
        TestSecrets.fillWallet(jdbc, coupleId, anId, 10);
        TestSecrets.open(mvc, an, opened, 3).andExpect(status().isOk());
        TestSecrets.save(mvc, an, opened).andExpect(status().isCreated());
        TestSecrets.delete(mvc, binh, opened).andExpect(status().isNoContent()); // BR-SC-12: An keeps the copy
        step();
        TestSecrets.sealedId(mvc, binh, "Chưa mở", "B chưa mở", 4);
        assertThat(a1).isPositive();

        breakupAndRunOut();

        assertThat(job.endOverdue()).isEqualTo(1);
        assertThat(TestBreakup.itemsOf(jdbc, coupleId, anId))
                .containsExactly(
                        "DIARY_ENTRY/OWN/PUBLISHED/A1",
                        "DIARY_ENTRY/OWN/DRAFT/A2 nháp",
                        "DIARY_ENTRY/SAVED/PUBLISHED/B1",
                        "SECRET/OWN/PRIVATE/S riêng",
                        "SECRET/OWN/SEALED/S niêm phong",
                        "SECRET/SAVED/OPENED/B mở");
        assertThat(TestBreakup.itemsOf(jdbc, coupleId, binhId))
                .containsExactly(
                        "DIARY_ENTRY/OWN/PUBLISHED/B1",
                        "DIARY_ENTRY/OWN/PUBLISHED/B2 không lưu",
                        "SECRET/OWN/SEALED/B chưa mở");
    }

    @Test
    void BR_BR_9_archiveApi_listDetailAndTabsOldestFirst() throws Exception {
        published(an, "Của An");
        step();
        long b1 = published(binh, "Của Bình");
        TestSaved.saveEntry(mvc, an, b1);
        step();
        TestSecrets.writeId(mvc, an, "Tựa", "Bí mật của An");
        breakupAndRunOut();
        job.endOverdue();
        LocalDate endedOn = LocalDate.ofInstant(clock.instant(), clock.getZone());

        TestBreakup.archives(mvc, an)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].partner.displayName").value("Bình"))
                .andExpect(jsonPath("$.items[0].startedOn").value("2026-11-17"))
                .andExpect(jsonPath("$.items[0].endedOn").value(endedOn.toString()))
                .andExpect(jsonPath("$.hasMore").value(false));
        long archiveId = TestBreakup.newestArchiveId(mvc, an);
        TestBreakup.archive(mvc, an, archiveId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.diaryCount").value(2))
                .andExpect(jsonPath("$.secretCount").value(1));
        TestBreakup.items(mvc, an, archiveId, "DIARY_ENTRY")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].content").value("Của An"))
                .andExpect(jsonPath("$.items[0].mine").value(true))
                .andExpect(jsonPath("$.items[0].origin").value("OWN"))
                .andExpect(jsonPath("$.items[0].authorName").value("An"))
                .andExpect(jsonPath("$.items[1].content").value("Của Bình"))
                .andExpect(jsonPath("$.items[1].mine").value(false))
                .andExpect(jsonPath("$.items[1].origin").value("SAVED"))
                .andExpect(jsonPath("$.items[1].authorName").value("Bình"))
                .andExpect(jsonPath("$.items[1].state").value("PUBLISHED"));
        TestBreakup.items(mvc, an, archiveId, "SECRET")
                .andExpect(jsonPath("$.items[0].title").value("Tựa"))
                .andExpect(jsonPath("$.items[0].state").value("PRIVATE"));
    }

    @Test
    void BR_BR_9_archiveTab_pagedOldestFirstWithCursor() throws Exception {
        for (int i = 1; i <= 21; i++) {
            TestDiary.insertEntry(
                    jdbc, coupleId, anId, "Trang " + i, clock.instant().plus(STEP.multipliedBy(i)));
        }
        breakupAndRunOut();
        job.endOverdue();
        long archiveId = TestBreakup.newestArchiveId(mvc, an);

        MvcResult first = TestBreakup.items(mvc, an, archiveId, "DIARY_ENTRY")
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.items[0].content").value("Trang 1"))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andReturn();
        String cursor = JsonPath.read(first.getResponse().getContentAsString(), "$.nextCursor");

        TestBreakup.items(mvc, an, archiveId, "DIARY_ENTRY", cursor)
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].content").value("Trang 21"))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    /**
     * BR-BR-5: every table holding a {@code couple_id} (found in the schema, so a table added later is checked too)
     * loses every row of the ended couple. The rows are checked to exist first, so the setup really covers them.
     */
    @Test
    void BR_BR_5_noTableKeepsRowsOfTheEndedCouple() throws Exception {
        long entryId = published(binh, "Nhật ký");
        TestSaved.saveEntry(mvc, an, entryId);
        TestSecrets.writeId(mvc, an, "Tựa", "Bí mật");
        TestStars.give(mvc, an, 2, "Cảm ơn").andExpect(status().isCreated());
        TestStatus.set(mvc, an, "Vui").andExpect(status().isOk());
        long eventId = TestEvents.createId(mvc, an, "Ngày quen", "2025-10-20", "DAY");
        jdbc.update(
                "INSERT INTO event_reminder (event_id, milestone_date, days_before, created_at) VALUES (?, ?, 3, ?)",
                eventId,
                LocalDate.of(2026, 1, 27),
                TestPairing.utc(clock.instant()));
        List<String> tables = coupleTables();
        assertThat(tables)
                .contains("diary_entry", "secret", "saved_item", "star_gift", "star_wallet", "status", "event");
        tables.forEach(table -> assertThat(rowsOfCouple(table)).as(table).isPositive());

        breakupAndRunOut();
        job.endOverdue();

        tables.forEach(table -> assertThat(rowsOfCouple(table)).as(table).isZero());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_reminder", Integer.class))
                .isZero();
        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("ENDED");
    }

    @Test
    void BR_BR_6_pairAgainWithTheSamePerson_newCoupleStartsEmpty_oldArchiveStays() throws Exception {
        published(an, "Ngày xưa");
        TestStars.give(mvc, binh, 3, "Cũ").andExpect(status().isCreated());
        breakupAndRunOut();
        job.endOverdue();
        assertThat(TestBreakup.currentCoupleOf(jdbc, anId)).isNull();
        assertThat(TestBreakup.currentCoupleOf(jdbc, binhId)).isNull();

        long requestId = TestPairing.sendTo(mvc, binh, an);
        long newCouple = TestPairing.id(TestPairing.act(mvc, an, requestId, "accept")
                .andExpect(status().isOk())
                .andReturn());

        assertThat(newCouple).isNotEqualTo(coupleId);
        TestDiary.timeline(mvc, an).andExpect(jsonPath("$.items").isEmpty());
        TestStars.wallet(mvc, an).andExpect(jsonPath("$.balance").value(0));
        TestBreakup.archives(mvc, an).andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void BR_BR_6_pairWithSomeoneElse() throws Exception {
        breakupAndRunOut();
        job.endOverdue();
        Browser chi = TestPairing.register(mvc, "chi@mail.com", "Chi");

        long requestId = TestPairing.sendTo(mvc, an, chi);

        TestPairing.act(mvc, chi, requestId, "accept").andExpect(status().isOk());
        TestBreakup.current(mvc, an).andExpect(jsonPath("$.partner.displayName").value("Chi"));
    }

    @Test
    void BR_BR_7_severalArchives_newestFirst_readableWithANewCouple_someoneElses404() throws Exception {
        breakupAndRunOut();
        job.endOverdue();
        long firstArchive = TestBreakup.newestArchiveId(mvc, an);
        long binhsArchive = TestBreakup.newestArchiveId(mvc, binh);
        long requestId = TestPairing.sendTo(mvc, an, binh);
        TestPairing.act(mvc, binh, requestId, "accept").andExpect(status().isOk());
        long secondCouple = jdbc.queryForObject("SELECT MAX(id) FROM couple", Long.class);
        breakupAndRunOut();
        job.endOverdue();
        Browser chi = TestPairing.register(mvc, "chi@mail.com", "Chi");
        TestPairing.act(mvc, chi, TestPairing.sendTo(mvc, an, chi), "accept").andExpect(status().isOk());

        MvcResult list = TestBreakup.archives(mvc, an)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn();
        Number newest = JsonPath.read(list.getResponse().getContentAsString(), "$.items[0].id");
        assertThat(newest.longValue()).isNotEqualTo(firstArchive);
        assertThat(jdbc.queryForObject("SELECT couple_id FROM archive WHERE id = ?", Long.class, newest.longValue()))
                .isEqualTo(secondCouple);
        TestBreakup.archive(mvc, an, firstArchive).andExpect(status().isOk());
        TestBreakup.archive(mvc, an, binhsArchive)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        TestBreakup.items(mvc, an, binhsArchive, "DIARY_ENTRY").andExpect(status().isNotFound());
    }

    @Test
    void BR_BR_8_bothToldOnce_jobRunTwiceChangesNothing() throws Exception {
        breakupAndRunOut();

        assertThat(job.endOverdue()).isEqualTo(1);
        assertThat(job.endOverdue()).isZero();

        assertThat(TestBreakup.archiveCount(jdbc)).isEqualTo(2);
        assertThat(TestNotifications.typesOf(jdbc, anId)).containsOnlyOnce("COUPLE_ENDED");
        assertThat(TestNotifications.typesOf(jdbc, binhId)).containsOnlyOnce("COUPLE_ENDED");
        assertThat(TestNotifications.contentsOf(jdbc, anId))
                .contains("Chuyện của bạn và Bình đã khép lại. Những gì bạn giữ nằm trong Kỷ niệm.");
        assertThat(TestNotifications.contentsOf(jdbc, binhId))
                .contains("Chuyện của bạn và An đã khép lại. Những gì bạn giữ nằm trong Kỷ niệm.");
    }

    /** A job running two days late does not move the end: ENDED is {@code pausedAt + 72h}, the real end. */
    @Test
    void BR_BR_4_jobRunningLate_recordsTheRealEnd() throws Exception {
        Instant realEnd = clock.instant().plus(TestBreakup.PAUSE);
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        clock.advance(TestBreakup.PAUSE.plus(Duration.ofDays(2)));

        job.endOverdue();

        assertThat(jdbc.queryForObject("SELECT ended_at FROM couple WHERE id = ?", LocalDateTime.class, coupleId))
                .isEqualTo(TestPairing.utc(realEnd));
        TestBreakup.archives(mvc, an)
                .andExpect(jsonPath("$.items[0].endedOn")
                        .value(LocalDate.ofInstant(realEnd, clock.getZone()).toString()));
    }

    /** One couple whose scenario fails (here: data broken on purpose) is logged and skipped; the others still end. */
    @Test
    void BR_BR_4_oneFailingCouple_doesNotStopTheJob() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        jdbc.update("UPDATE users SET current_couple_id = NULL WHERE id = ?", binhId); // release would free 1, not 2
        long chi = TestPairing.insertUser(jdbc, "Chi", clock.instant());
        long dung = TestPairing.insertUser(jdbc, "Dũng", clock.instant());
        long other = TestPairing.insertCouple(jdbc, chi, dung, clock.instant());
        TestPairing.pause(jdbc, other, chi, clock.instant());
        clock.advance(TestBreakup.PAUSE);

        assertThat(job.endOverdue()).isEqualTo(1);

        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("PAUSED"); // rolled back, retried next run
        assertThat(TestBreakup.coupleStatus(jdbc, other)).isEqualTo("ENDED");
    }

    @Test
    void BR_NT_4_notificationsOfTheCoupleStayAfterEnded() throws Exception {
        breakupAndRunOut();
        job.endOverdue();

        assertThat(TestNotifications.typesOf(jdbc, anId)).contains("PAIR_REQUEST_ACCEPTED");
        assertThat(TestNotifications.typesOf(jdbc, binhId)).contains("BREAKUP_STARTED");
    }

    @Test
    void BR_BR_4_jobOneMicrosecondBeforeTheEnd_endsNothing() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        clock.advance(TestBreakup.PAUSE.minus(1, ChronoUnit.MICROS));

        assertThat(job.endOverdue()).isZero();

        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("PAUSED");
        assertThat(TestBreakup.archiveCount(jdbc)).isZero();
    }

    @Test
    void BR_BR_4_activeCouple_neverEnded() throws Exception {
        clock.advance(Duration.ofDays(10));

        assertThat(job.endOverdue()).isZero();
        assertThat(ending.end(coupleId, clock.instant())).isFalse();

        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("ACTIVE");
    }

    @Test
    void endingScenario_insideATransaction_refused() throws Exception {
        breakupAndRunOut();

        assertThatThrownBy(() -> transactions.executeWithoutResult(s -> ending.endIfOverdue(anId)))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> transactions.executeWithoutResult(s -> ending.end(coupleId, clock.instant())))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("PAUSED");
    }

    /** An presses "Chia tay" and the 3 days run out; nothing is recorded until something ends the couple. */
    private void breakupAndRunOut() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        clock.advance(TestBreakup.PAUSE);
    }

    private long published(Browser author, String content) throws Exception {
        long id = TestDiary.writeId(mvc, author, content);
        TestDiary.publish(mvc, author, id).andExpect(status().isOk());
        return id;
    }

    private void step() {
        clock.advance(STEP);
    }

    private List<String> coupleTables() {
        return jdbc.queryForList("""
                SELECT table_name FROM information_schema.columns
                WHERE table_schema = DATABASE() AND column_name = 'couple_id' AND table_name <> 'archive'
                ORDER BY table_name""", String.class);
    }

    private int rowsOfCouple(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM `" + table + "` WHERE couple_id = ?", Integer.class, coupleId);
    }
}
