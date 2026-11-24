package com.project.lovesecret.pairing;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestPairing;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** SPEC BR-PC-1, BR-PR-1…6, BR-PR-12, BR-PR-13, BR-PR-14: who may send a pair request to whom. */
@IntegrationTest
class PairRequestSendTest {

    private static final Duration MICRO = Duration.ofNanos(1_000);

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    private Browser lan;
    private Browser khoa;

    @BeforeEach
    void twoPeople() throws Exception {
        lan = TestPairing.register(mvc, "lan@mail.com", "Lan");
        khoa = TestPairing.register(mvc, "khoa@mail.com", "Khoa");
    }

    // ---------------------------------------------------------------- success, BR-PC-1, BR-PR-14

    @Test
    void BR_PR_14_successfulSend_showsTheReceiversNameOnly() throws Exception {
        MvcResult result = TestPairing.send(mvc, lan, TestPairing.pairCode(mvc, khoa))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/pair-requests/")))
                .andExpect(jsonPath("$.direction").value("OUTGOING"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.counterpart.displayName").value("Khoa"))
                .andExpect(jsonPath("$.expiresAt").value("2026-11-20T02:00:00Z"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("khoa@mail.com");
    }

    @Test
    void BR_PC_1_sendAcceptsCodeWithOrWithoutDashAnyCase() throws Exception {
        String code = TestPairing.pairCode(mvc, khoa);
        String typed = " " + code.substring(0, 4).toLowerCase() + "-"
                + code.substring(4).toLowerCase() + " ";

        TestPairing.send(mvc, lan, typed).andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- BR-PR-1/2/3 (sender checks, not counted)

    @Test
    void BR_PR_1_pairedSender_409AlreadyPaired_notCounted() throws Exception {
        TestPairing.Pair pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        int before = countedSends("an@mail.com"); // the send that paired them

        TestPairing.send(mvc, pair.a(), TestPairing.pairCode(mvc, khoa))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_PAIRED"));
        assertThat(countedSends("an@mail.com")).isEqualTo(before);
    }

    @Test
    void BR_PR_2_senderWithPendingOutgoing_409_notCounted() throws Exception {
        TestPairing.sendTo(mvc, lan, khoa);
        Browser minh = TestPairing.register(mvc, "minh@mail.com", "Minh");

        TestPairing.send(mvc, lan, TestPairing.pairCode(mvc, minh))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OUTGOING_PAIR_REQUEST_PENDING"));
        assertThat(countedSends("lan@mail.com")).isEqualTo(1);
    }

    @Test
    void BR_PR_3_senderWithPendingIncoming_409_notCounted() throws Exception {
        TestPairing.sendTo(mvc, lan, khoa);

        TestPairing.send(mvc, khoa, TestPairing.unusedCode())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INCOMING_PAIR_REQUESTS_PENDING"));
        assertThat(countedSends("khoa@mail.com")).isZero();
    }

    // ---------------------------------------------------------------- BR-PR-4/5

    /** Every BR-PR-4 failure gives exactly the same answer, so none of them can be told apart. */
    @Test
    void BR_PR_5_everyBrPr4Failure_looksTheSame() throws Exception {
        Browser declined = TestPairing.register(mvc, "tu-choi@mail.com", "Từ chối");
        long declinedRequest = TestPairing.sendTo(mvc, lan, declined);
        TestPairing.act(mvc, declined, declinedRequest, "decline").andExpect(status().isOk());
        TestPairing.Pair paired = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        Browser closed = TestPairing.register(mvc, "dong@mail.com", "Đóng");
        turnOffRequests(closed);

        List<String> codes = List.of(
                TestPairing.unusedCode(), // does not exist
                TestPairing.pairCode(mvc, lan), // own code
                TestPairing.pairCode(mvc, paired.b()), // owner already paired
                TestPairing.pairCode(mvc, closed), // owner does not accept requests (BR-PR-13)
                TestPairing.pairCode(mvc, declined)); // declined less than 24h ago (BR-PR-12)
        List<String> bodies = new ArrayList<>();
        for (String code : codes) {
            MvcResult result = TestPairing.send(mvc, lan, code)
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("PAIR_REQUEST_REJECTED"))
                    .andExpect(jsonPath("$.message").value("Không thể gửi yêu cầu tới mã này."))
                    .andExpect(jsonPath("$.fields.pairCode").value("Không thể gửi yêu cầu tới mã này."))
                    .andReturn();
            bodies.add(result.getResponse().getContentAsString());
        }

        assertThat(bodies).containsOnly(bodies.getFirst());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pair_request WHERE status = 'PENDING'", Integer.class))
                .isZero();
    }

    // ---------------------------------------------------------------- BR-PR-6

    @Test
    void BR_PR_6_failedSendsCount_eleventhSendSameDay_429() throws Exception {
        for (int i = 0; i < 10; i++) {
            TestPairing.send(mvc, lan, TestPairing.unusedCode()).andExpect(status().isUnprocessableContent());
        }

        TestPairing.send(mvc, lan, TestPairing.pairCode(mvc, khoa))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("PAIR_REQUEST_DAILY_LIMIT"));
        assertThat(countedSends("lan@mail.com")).isEqualTo(10);
    }

    @Test
    void BR_PR_6_successfulSendsCountToo() throws Exception {
        for (int i = 0; i < 10; i++) {
            Browser receiver = TestPairing.register(mvc, "nguoi" + i + "@mail.com", "Người " + i);
            long id = TestPairing.sendTo(mvc, lan, receiver);
            TestPairing.act(mvc, lan, id, "cancel").andExpect(status().isOk());
        }

        TestPairing.send(mvc, lan, TestPairing.pairCode(mvc, khoa)).andExpect(status().isTooManyRequests());
    }

    @Test
    void BR_PR_6_formatErrorsDoNotCount() throws Exception {
        for (String wrong : List.of("abc", "K7M2-QX90", "")) {
            TestPairing.send(mvc, lan, wrong)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.fields.pairCode").exists());
        }

        assertThat(countedSends("lan@mail.com")).isZero();
    }

    /** The day is the calendar day in Ho Chi Minh City: −1µs still today, 00:00 and +1µs the next day. */
    @Test
    void BR_PR_6_limitResetsAtMidnightHcm() throws Exception {
        clock.set(LocalDateTime.of(2026, 11, 17, 23, 59, 59, 999_999_000));
        for (int i = 0; i < 10; i++) {
            TestPairing.send(mvc, lan, TestPairing.unusedCode()).andExpect(status().isUnprocessableContent());
        }
        TestPairing.send(mvc, lan, TestPairing.unusedCode()).andExpect(status().isTooManyRequests());

        clock.advance(MICRO); // 18/11 00:00:00 HCM
        TestPairing.send(mvc, lan, TestPairing.unusedCode()).andExpect(status().isUnprocessableContent());

        clock.advance(MICRO);
        TestPairing.send(mvc, lan, TestPairing.pairCode(mvc, khoa)).andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- BR-PR-12

    /** −1µs before the 24h cooldown ends: refused; exactly at it and +1µs: allowed. */
    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 1})
    void BR_PR_12_resendAround24hAfterDecline(long microsFromEnd) throws Exception {
        long first = TestPairing.sendTo(mvc, lan, khoa);
        TestPairing.act(mvc, khoa, first, "decline").andExpect(status().isOk());
        String code = TestPairing.pairCode(mvc, khoa);

        clock.advance(Duration.ofHours(24).plusNanos(microsFromEnd * 1_000));

        int expected = microsFromEnd < 0 ? 422 : 201;
        TestPairing.send(mvc, lan, code).andExpect(status().is(expected));
    }

    @Test
    void BR_PR_12_cooldownOnlyAppliesToWhoDeclined() throws Exception {
        long first = TestPairing.sendTo(mvc, lan, khoa);
        TestPairing.act(mvc, khoa, first, "decline");
        Browser minh = TestPairing.register(mvc, "minh@mail.com", "Minh");

        TestPairing.send(mvc, lan, TestPairing.pairCode(mvc, minh)).andExpect(status().isCreated());
    }

    @Test
    void BR_PR_12_declineAllAppliesCooldown() throws Exception {
        TestPairing.sendTo(mvc, lan, khoa);
        mvc.perform(khoa.apply(post("/api/pair-requests/decline-all")).with(csrf()))
                .andExpect(jsonPath("$.declinedCount").value(1));

        TestPairing.send(mvc, lan, TestPairing.pairCode(mvc, khoa)).andExpect(status().isUnprocessableContent());
    }

    @Test
    void BR_PR_12_cancelDoesNotStartCooldown() throws Exception {
        long first = TestPairing.sendTo(mvc, lan, khoa);
        TestPairing.act(mvc, lan, first, "cancel").andExpect(status().isOk());

        TestPairing.send(mvc, lan, TestPairing.pairCode(mvc, khoa)).andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- BR-PR-13

    @Test
    void BR_PR_13_toggleOff_sendRejected_toggleOnAgain_sendWorks() throws Exception {
        turnOffRequests(khoa);
        String code = TestPairing.pairCode(mvc, khoa);

        TestPairing.send(mvc, lan, code).andExpect(status().isUnprocessableContent());

        setRequests(khoa, true);
        TestPairing.send(mvc, lan, code).andExpect(status().isCreated());
    }

    @Test
    void BR_PR_13_toggleOff_existingPendingStillAcceptable() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);

        turnOffRequests(khoa);

        TestPairing.act(mvc, khoa, requestId, "accept").andExpect(status().isOk());
    }

    private void turnOffRequests(Browser browser) throws Exception {
        setRequests(browser, false);
    }

    private void setRequests(Browser browser, boolean on) throws Exception {
        mvc.perform(browser.apply(patch("/api/users/me"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("acceptPairRequests", on)))
                .andExpect(status().isOk());
    }

    private int countedSends(String email) {
        return jdbc.queryForObject(
                "SELECT COALESCE(SUM(q.used), 0) FROM daily_quota q JOIN users u ON u.id = q.user_id "
                        + "WHERE u.email = ? AND q.quota_type = 'PAIR_REQUEST'",
                Integer.class,
                email);
    }
}
