package com.project.lovesecret.breakup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestBreakup;
import com.project.lovesecret.support.TestDiary;
import com.project.lovesecret.support.TestNotifications;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestSaved;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A couple whose PAUSED time ran out before the job did (BR-BR-3, SPEC §7.3, DATA-MODEL §3.1): it already counts as
 * ENDED everywhere, and the entry points that meet it record ENDED at once. No job runs in these tests.
 */
@IntegrationTest
class LateEndingTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    Browser an;
    Browser binh;
    long anId;
    long coupleId;
    long binhsEntry;

    @BeforeEach
    void runOutCouple() throws Exception {
        TestPairing.Pair pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        an = pair.a();
        binh = pair.b();
        coupleId = pair.coupleId();
        anId = TestPairing.userId(jdbc, "an@mail.com");
        binhsEntry = TestDiary.writeId(mvc, binh, "Trang của Bình");
        TestDiary.publish(mvc, binh, binhsEntry).andExpect(status().isOk());
        TestBreakup.breakup(mvc, an).andExpect(status().isOk());
        clock.advance(TestBreakup.PAUSE);
    }

    @Test
    void BR_BR_3_overBeforeTheJob_readsAndSavesRefused_nothingRecorded() throws Exception {
        TestDiary.timeline(mvc, an)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
        TestSaved.save(mvc, an, TestSaved.DIARY_ENTRY, binhsEntry)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
        TestBreakup.breakup(mvc, binh)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));

        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("PAUSED");
        assertThat(TestBreakup.archiveCount(jdbc)).isZero();
    }

    @Test
    void BR_BR_3_currentCouple_recordsEndedAtOnce() throws Exception {
        TestBreakup.current(mvc, binh)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));

        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("ENDED");
        assertThat(TestBreakup.archiveCount(jdbc)).isEqualTo(2);
        assertThat(TestBreakup.currentCoupleOf(jdbc, anId)).isNull();
        assertThat(TestNotifications.typesOf(jdbc, anId)).containsOnlyOnce("COUPLE_ENDED");
    }

    @Test
    void BR_BR_7_archiveList_recordsEndedAtOnce() throws Exception {
        TestBreakup.archives(mvc, an)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].partner.displayName").value("Bình"));

        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("ENDED");
    }

    @Test
    void BR_BR_6_sendToSomeoneWhoseCoupleRanOut_succeeds() throws Exception {
        Browser chi = TestPairing.register(mvc, "chi@mail.com", "Chi");

        TestPairing.send(mvc, chi, TestPairing.pairCode(mvc, an)).andExpect(status().isCreated());

        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("ENDED");
    }

    @Test
    void BR_BR_6_sendFromSomeoneWhoseCoupleRanOut_succeeds() throws Exception {
        Browser chi = TestPairing.register(mvc, "chi@mail.com", "Chi");

        TestPairing.send(mvc, an, TestPairing.pairCode(mvc, chi)).andExpect(status().isCreated());

        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("ENDED");
    }

    /** A request older than the breakup cannot exist (BR-PR-10), so it is inserted directly to reach this path. */
    @Test
    void BR_BR_6_acceptWhileOwnCoupleRanOut_succeeds() throws Exception {
        Browser chi = TestPairing.register(mvc, "chi@mail.com", "Chi");
        long chiId = TestPairing.userId(jdbc, "chi@mail.com");
        long requestId = TestPairing.insertPendingRequest(jdbc, chiId, anId, clock.instant());

        TestPairing.act(mvc, an, requestId, "accept").andExpect(status().isOk());

        assertThat(TestBreakup.coupleStatus(jdbc, coupleId)).isEqualTo("ENDED");
        TestBreakup.current(mvc, chi)
                .andExpect(jsonPath("$.partner.displayName").value("An"));
    }
}
