package com.project.lovesecret.breakup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** "Chia tay" and "Khôi phục" through the REST API (SPEC 5.7 BR-BR-1…3). */
@IntegrationTest
class BreakupApiTest {

    private static final String BREAKUP_STARTED = "BREAKUP_STARTED";
    private static final String COUPLE_RESTORED = "COUPLE_RESTORED";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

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
    void BR_BR_1_breakup_pausesRecordsWhoAndWhen_notifiesPartner() throws Exception {
        String restoreUntil = clock.instant().plus(TestBreakup.PAUSE).toString();

        TestBreakup.breakup(mvc, an)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAUSED"))
                .andExpect(jsonPath("$.breakup.initiatedByMe").value(true))
                .andExpect(jsonPath("$.breakup.pausedAt").value(clock.instant().toString()))
                .andExpect(jsonPath("$.breakup.restoreUntil").value(restoreUntil))
                .andExpect(jsonPath("$.breakup.remainingMs").value(TestBreakup.PAUSE.toMillis()));

        Map<String, Object> row = jdbc.queryForMap("SELECT status, paused_by_id FROM couple WHERE id = ?", coupleId);
        assertThat(row).containsEntry("status", "PAUSED").containsEntry("paused_by_id", anId);
        assertThat(TestNotifications.typesOf(jdbc, binhId)).containsOnlyOnce(BREAKUP_STARTED);
        assertThat(TestNotifications.contentsOf(jdbc, binhId))
                .contains("An đã bấm chia tay. Trong 3 ngày tới An vẫn có thể quay lại.");
        assertThat(TestNotifications.typesOf(jdbc, anId)).doesNotContain(BREAKUP_STARTED);
    }

    @Test
    void BR_BR_1_currentCouple_showsTheBreakupToBoth() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        clock.advance(Duration.ofHours(1));

        TestBreakup.current(mvc, binh)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAUSED"))
                .andExpect(jsonPath("$.breakup.initiatedByMe").value(false))
                .andExpect(jsonPath("$.breakup.remainingMs")
                        .value(Duration.ofHours(71).toMillis()));
        TestBreakup.current(mvc, an)
                .andExpect(jsonPath("$.breakup.initiatedByMe").value(true));
    }

    @Test
    void BR_BR_1_activeCouple_hasNoBreakup() throws Exception {
        TestBreakup.current(mvc, an)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.breakup").isEmpty());
    }

    @Test
    void BR_BR_1_withoutCouple_403NotInCouple() throws Exception {
        Browser single = TestPairing.register(mvc, "mot@mail.com", "Một");

        TestBreakup.breakup(mvc, single)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
        TestBreakup.restore(mvc, single)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
    }

    @Test
    void BR_BR_2_breakupAgain_409CouplePaused_byEitherPerson() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());

        TestBreakup.breakup(mvc, an)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));
        TestBreakup.breakup(mvc, binh)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));

        assertThat(jdbc.queryForObject("SELECT paused_by_id FROM couple WHERE id = ?", Long.class, coupleId))
                .isEqualTo(anId);
        assertThat(TestNotifications.typesOf(jdbc, binhId)).containsOnlyOnce(BREAKUP_STARTED);
    }

    @Test
    void BR_BR_2_whilePaused_everyWriteRefused_savingStillWorks() throws Exception {
        long entryId = TestDiary.writeId(mvc, binh, "Trang của Bình");
        TestDiary.publish(mvc, binh, entryId).andExpect(status().isOk());
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());

        expectPaused(TestDiary.write(mvc, an, "Viết thêm"));
        expectPaused(TestStars.give(mvc, an, 1, "Cảm ơn"));
        expectPaused(TestSecrets.write(mvc, an, "Tựa", "Bí mật"));
        expectPaused(TestStatus.set(mvc, an, "Buồn"));
        expectPaused(TestEvents.create(mvc, an, "Ngày quen", "2025-10-20", "DAY"));
        long savedItemId = TestSaved.saveEntry(mvc, an, entryId);
        TestSaved.unsave(mvc, an, savedItemId).andExpect(status().isNoContent());
    }

    @Test
    void BR_BR_3_restoreByInitiator_activeAgain_notifiesPartner() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        clock.advance(Duration.ofHours(10));

        TestBreakup.restore(mvc, an)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.breakup").isEmpty());

        Map<String, Object> row =
                jdbc.queryForMap("SELECT status, paused_at, paused_by_id FROM couple WHERE id = ?", coupleId);
        assertThat(row)
                .containsEntry("status", "ACTIVE")
                .containsEntry("paused_at", null)
                .containsEntry("paused_by_id", null);
        assertThat(TestNotifications.contentsOf(jdbc, binhId)).contains("An đã khôi phục, hai bạn lại bên nhau.");
        assertThat(TestNotifications.typesOf(jdbc, anId)).doesNotContain(COUPLE_RESTORED);
        TestStatus.set(mvc, an, "Vui lại").andExpect(status().isOk());
    }

    @Test
    void BR_BR_3_restoreByPartner_403RestoreNotAllowed() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());

        TestBreakup.restore(mvc, binh)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RESTORE_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("Chỉ người bấm chia tay mới khôi phục được."));

        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("PAUSED");
    }

    @Test
    void BR_BR_3_restoreOneMicrosecondBeforeTheEnd_succeeds() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        clock.advance(TestBreakup.PAUSE.minus(1, ChronoUnit.MICROS));

        TestBreakup.restore(mvc, an)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void BR_BR_3_restoreAtTheEnd_409WindowClosed_evenBeforeTheJob() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        clock.advance(TestBreakup.PAUSE);

        TestBreakup.restore(mvc, an)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESTORE_WINDOW_CLOSED"))
                .andExpect(jsonPath("$.message").value("Đã quá 3 ngày nên không khôi phục được nữa."));

        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("PAUSED"); // only derived, not recorded
        assertThat(TestNotifications.typesOf(jdbc, binhId)).doesNotContain(COUPLE_RESTORED);
    }

    @Test
    void BR_BR_3_restoreAfterTheEnd_409WindowClosed() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        clock.advance(TestBreakup.PAUSE.plus(1, ChronoUnit.MICROS));

        TestBreakup.restore(mvc, an)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESTORE_WINDOW_CLOSED"));
    }

    @Test
    void BR_BR_3_partnerRestoringAfterTheEnd_stillRestoreNotAllowed() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        clock.advance(TestBreakup.PAUSE);

        TestBreakup.restore(mvc, binh)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RESTORE_NOT_ALLOWED"));
    }

    /** Once ENDED is recorded (here by opening a page), neither of them has a couple to restore any more. */
    @Test
    void BR_BR_3_restoreAfterEndedWasRecorded_403NotInCouple() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        clock.advance(TestBreakup.PAUSE);
        TestBreakup.current(mvc, an).andExpect(status().isForbidden());

        TestBreakup.restore(mvc, an)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("ENDED");
    }

    @Test
    void BR_BR_3_restoreWhenActive_succeedsAndChangesNothing() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        TestBreakup.restore(mvc, an).andExpect(status().isOk());

        TestBreakup.restore(mvc, an)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        TestBreakup.restore(mvc, binh)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertThat(TestNotifications.typesOf(jdbc, binhId)).containsOnlyOnce(COUPLE_RESTORED);
    }

    @Test
    void BR_BR_1_breakupAgainAfterRestore_startsANewWindow() throws Exception {
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        TestBreakup.restore(mvc, an).andExpect(status().isOk());
        clock.advance(Duration.ofDays(5));

        TestBreakup.breakup(mvc, binh)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.breakup.restoreUntil")
                        .value(clock.instant().plus(TestBreakup.PAUSE).toString()));
        TestBreakup.restore(mvc, an).andExpect(status().isForbidden());
    }

    private static void expectPaused(org.springframework.test.web.servlet.ResultActions result) throws Exception {
        result.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));
    }
}
