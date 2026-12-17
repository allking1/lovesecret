package com.project.lovesecret.pairing;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.pairing.service.PairRequestExpiryJob;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestNotifications;
import com.project.lovesecret.support.TestPairing;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** SPEC BR-PR-7…11, BR-PR-14 and the couple that results: what happens to a request after it is sent. */
@IntegrationTest
class PairRequestLifecycleTest {

    private static final Duration TTL = Duration.ofHours(72);
    private static final Duration MICRO = Duration.ofNanos(1_000);

    // BR-PR-15: what a 409 PAIR_REQUEST_NOT_PENDING says, one text per current status.
    private static final String WAS_ACCEPTED = "Lời mời này đã được đồng ý.";
    private static final String WAS_DECLINED = "Lời mời này đã bị từ chối.";
    private static final String WAS_CANCELLED = "Lời mời này đã bị hủy.";
    private static final String HAS_EXPIRED = "Lời mời này đã hết hạn.";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    PairRequestExpiryJob expiryJob;

    private Browser lan;
    private Browser khoa;

    @BeforeEach
    void twoPeople() throws Exception {
        lan = TestPairing.register(mvc, "lan@mail.com", "Lan");
        khoa = TestPairing.register(mvc, "khoa@mail.com", "Khoa");
    }

    // ---------------------------------------------------------------- accept → couple

    @Test
    void BR_PR_10_acceptCreatesAnActiveCouple_bothSeeIt() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);

        TestPairing.act(mvc, khoa, requestId, "accept")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.partner.displayName").value("Lan"))
                .andExpect(jsonPath("$.startedOn").value("2026-11-17"))
                .andExpect(jsonPath("$.dayNumber").value(1));

        couple(lan)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.partner.displayName").value("Khoa"));
        clock.advance(Duration.ofDays(1));
        couple(khoa).andExpect(jsonPath("$.dayNumber").value(2));
        assertThat(TestPairing.statusOf(jdbc, requestId)).isEqualTo("ACCEPTED");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(DISTINCT current_couple_id) FROM users WHERE current_couple_id IS NOT NULL",
                        Integer.class))
                .isEqualTo(1);
    }

    @Test
    void couplesCurrent_notPaired_403NotInCouple() throws Exception {
        couple(lan)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"))
                .andExpect(jsonPath("$.message").value("Bạn chưa ghép đôi."));
    }

    @Test
    void BR_PR_10_acceptCancelsOtherPendingOfBoth_butNotStrangersNorOverdueOnes() throws Exception {
        long lanId = TestPairing.userId(jdbc, "lan@mail.com");
        long khoaId = TestPairing.userId(jdbc, "khoa@mail.com");
        Instant now = clock.instant();
        long c = TestPairing.insertUser(jdbc, "C", now);
        long d = TestPairing.insertUser(jdbc, "D", now);
        long e = TestPairing.insertUser(jdbc, "E", now);
        long f = TestPairing.insertUser(jdbc, "F", now);
        long g = TestPairing.insertUser(jdbc, "G", now);
        long khoaToE = TestPairing.insertPendingRequest(jdbc, khoaId, e, now.minusSeconds(60)); // receiver's outgoing
        long accepted = TestPairing.sendTo(mvc, lan, khoa);
        long cToLan = TestPairing.insertPendingRequest(jdbc, c, lanId, now); // sender's incoming
        long dToKhoa = TestPairing.insertPendingRequest(jdbc, d, khoaId, now); // receiver's incoming
        long strangers = TestPairing.insertPendingRequest(jdbc, f, g, now);
        long overdue = TestPairing.insertPendingRequest(jdbc, g, lanId, now.minus(TTL)); // job's business

        TestPairing.act(mvc, khoa, accepted, "accept").andExpect(status().isOk());

        assertThat(List.of(khoaToE, cToLan, dToKhoa).stream()
                        .map(id -> TestPairing.statusOf(jdbc, id))
                        .toList())
                .containsOnly("CANCELLED");
        assertThat(TestPairing.statusOf(jdbc, strangers)).isEqualTo("PENDING");
        assertThat(TestPairing.statusOf(jdbc, overdue)).isEqualTo("PENDING");
    }

    // ---------------------------------------------------------------- BR-PR-7

    @Test
    void BR_PR_7_senderCancels() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);

        TestPairing.act(mvc, lan, requestId, "cancel")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.counterpart.displayName").value("Khoa"));
        TestPairing.act(mvc, khoa, requestId, "accept")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAIR_REQUEST_NOT_PENDING"));
    }

    @Test
    void BR_PR_7_receiverCannotCancel_403_senderCannotAcceptOrDecline_403() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);

        TestPairing.act(mvc, khoa, requestId, "cancel")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        TestPairing.act(mvc, lan, requestId, "accept").andExpect(status().isForbidden());
        TestPairing.act(mvc, lan, requestId, "decline").andExpect(status().isForbidden());
        assertThat(TestPairing.statusOf(jdbc, requestId)).isEqualTo("PENDING");
    }

    /** §7.1: a request of other people is answered exactly like one that does not exist. */
    @Test
    void BR_PR_7_strangerGets404_likeAMissingRequest() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);
        Browser stranger = TestPairing.register(mvc, "la@mail.com", "Người lạ");

        List<String> bodies = new ArrayList<>();
        for (long id : List.of(requestId, 999_999L)) {
            bodies.add(mvc.perform(stranger.apply(get("/api/pair-requests/" + id)))
                    .andExpect(status().isNotFound())
                    .andReturn()
                    .getResponse()
                    .getContentAsString());
            for (String action : List.of("accept", "decline", "cancel")) {
                TestPairing.act(mvc, stranger, id, action)
                        .andExpect(status().isNotFound())
                        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
            }
        }
        assertThat(bodies.get(0)).isEqualTo(bodies.get(1));
    }

    @Test
    void BR_PR_9_receiverDeclines() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);

        TestPairing.act(mvc, khoa, requestId, "decline")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.direction").value("INCOMING"));
        TestPairing.act(mvc, khoa, requestId, "decline").andExpect(status().isConflict());
        mvc.perform(lan.apply(get("/api/pair-requests/" + requestId)))
                .andExpect(jsonPath("$.status").value("DECLINED"));
    }

    // ---------------------------------------------------------------- BR-PR-8

    @Test
    void BR_PR_8_oneMicrosecondBeforeTheDeadline_stillPendingAndAcceptable() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);
        clock.advance(TTL.minus(MICRO));

        fetch(lan, requestId).andExpect(jsonPath("$.status").value("PENDING"));
        TestPairing.act(mvc, khoa, requestId, "accept").andExpect(status().isOk());
    }

    @Test
    void BR_PR_8_atTheDeadline_expired_notAcceptable_evenBeforeTheJob() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);
        clock.advance(TTL);

        fetch(lan, requestId).andExpect(jsonPath("$.status").value("EXPIRED"));
        fetch(khoa, requestId).andExpect(jsonPath("$.status").value("EXPIRED"));
        TestPairing.act(mvc, khoa, requestId, "accept")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAIR_REQUEST_NOT_PENDING"));
        TestPairing.act(mvc, khoa, requestId, "decline").andExpect(status().isConflict());
        TestPairing.act(mvc, lan, requestId, "cancel").andExpect(status().isConflict());
        assertThat(TestPairing.statusOf(jdbc, requestId)).isEqualTo("PENDING"); // only the job records it
    }

    @Test
    void BR_PR_8_afterTheDeadline_noLongerCountsForBrPr2AndBrPr3() throws Exception {
        TestPairing.sendTo(mvc, lan, khoa);
        Browser minh = TestPairing.register(mvc, "minh@mail.com", "Minh");
        clock.advance(TTL.plus(MICRO));

        list(lan, "outgoing").andExpect(jsonPath("$.items").isEmpty());
        list(khoa, "incoming").andExpect(jsonPath("$.items").isEmpty());
        TestPairing.send(mvc, khoa, TestPairing.pairCode(mvc, minh)).andExpect(status().isCreated()); // BR-PR-3
        Browser tu = TestPairing.register(mvc, "tu@mail.com", "Tú");
        TestPairing.send(mvc, lan, TestPairing.pairCode(mvc, tu)).andExpect(status().isCreated()); // BR-PR-2
    }

    @Test
    void BR_PR_8_expiryJobFinalizes_idempotent() throws Exception {
        long overdue = TestPairing.sendTo(mvc, lan, khoa);
        clock.advance(TTL.minus(Duration.ofHours(1)));
        Browser minh = TestPairing.register(mvc, "minh@mail.com", "Minh");
        Browser tu = TestPairing.register(mvc, "tu@mail.com", "Tú");
        long young = TestPairing.sendTo(mvc, minh, tu);
        clock.advance(Duration.ofHours(1));

        assertThat(expiryJob.expireOverdue()).isEqualTo(1);
        assertThat(expiryJob.expireOverdue()).isZero();

        assertThat(TestPairing.statusOf(jdbc, overdue)).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject(
                        "SELECT resolved_at IS NOT NULL FROM pair_request WHERE id = ?", Boolean.class, overdue))
                .isTrue();
        assertThat(TestPairing.statusOf(jdbc, young)).isEqualTo("PENDING");
        fetch(lan, overdue).andExpect(jsonPath("$.status").value("EXPIRED"));
    }

    // ---------------------------------------------------------------- BR-PR-9 (list, pagination)

    @Test
    void BR_PR_9_receiverSeesMultipleIncoming_newestFirst_paginated() throws Exception {
        long khoaId = TestPairing.userId(jdbc, "khoa@mail.com");
        Instant base = clock.instant().minus(Duration.ofHours(1));
        for (int i = 0; i < 25; i++) {
            long sender = TestPairing.insertUser(jdbc, "Người " + i, base);
            // two pairs share a timestamp so the id breaks the tie
            Instant createdAt = base.plusSeconds(i == 11 ? 10 : i == 21 ? 20 : i);
            TestPairing.insertPendingRequest(jdbc, sender, khoaId, createdAt);
        }
        List<Long> expected =
                jdbc.queryForList("SELECT id FROM pair_request ORDER BY created_at DESC, id DESC", Long.class);

        MvcResult first = list(khoa, "incoming")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.items[0].direction").value("INCOMING"))
                .andReturn();
        String cursor = JsonPath.read(first.getResponse().getContentAsString(), "$.nextCursor");
        MvcResult second = mvc.perform(khoa.apply(get("/api/pair-requests"))
                        .param("direction", "incoming")
                        .param("cursor", cursor))
                .andExpect(jsonPath("$.items.length()").value(5))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.nextCursor").doesNotExist())
                .andReturn();

        List<Long> seen = new ArrayList<>(ids(first));
        seen.addAll(ids(second));
        assertThat(seen).containsExactlyElementsOf(expected);
    }

    @Test
    void BR_PR_9_badCursorOrDirection_400() throws Exception {
        mvc.perform(khoa.apply(get("/api/pair-requests"))
                        .param("direction", "incoming")
                        .param("cursor", "%%%"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.cursor").exists());
        mvc.perform(khoa.apply(get("/api/pair-requests")).param("direction", "sideways"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(khoa.apply(get("/api/pair-requests"))).andExpect(status().isBadRequest());
    }

    @Test
    void BR_PR_9_outgoingListShowsTheLiveRequest() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);

        list(lan, "outgoing")
                .andExpect(jsonPath("$.items[0].id").value(requestId))
                .andExpect(jsonPath("$.items[0].direction").value("OUTGOING"))
                .andExpect(jsonPath("$.items[0].counterpart.displayName").value("Khoa"));
        list(lan, "incoming").andExpect(jsonPath("$.items").isEmpty());
    }

    // ---------------------------------------------------------------- BR-PR-11

    @Test
    void BR_PR_11_acceptAfterReceiverPaired_409() throws Exception {
        Browser minh = TestPairing.register(mvc, "minh@mail.com", "Minh");
        long fromLan = TestPairing.sendTo(mvc, lan, khoa);
        long fromMinh = TestPairing.sendTo(mvc, minh, khoa);
        TestPairing.act(mvc, khoa, fromLan, "accept").andExpect(status().isOk());

        TestPairing.act(mvc, khoa, fromMinh, "accept")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_PAIRED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM couple", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void BR_PR_11_acceptExpired_409() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);
        clock.advance(TTL.plus(MICRO));

        TestPairing.act(mvc, khoa, requestId, "accept")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAIR_REQUEST_NOT_PENDING"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM couple", Integer.class))
                .isZero();
    }

    // ---------------------------------------------------------------- decline all

    @Test
    void BR_PR_3_declineAll_declinesEveryLiveIncoming_thenSendingWorks() throws Exception {
        Browser minh = TestPairing.register(mvc, "minh@mail.com", "Minh");
        long fromLan = TestPairing.sendTo(mvc, lan, khoa);
        long fromMinh = TestPairing.sendTo(mvc, minh, khoa);

        mvc.perform(khoa.apply(post("/api/pair-requests/decline-all")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.declinedCount").value(2));

        assertThat(List.of(TestPairing.statusOf(jdbc, fromLan), TestPairing.statusOf(jdbc, fromMinh)))
                .containsOnly("DECLINED");
        TestPairing.send(mvc, khoa, TestPairing.unusedCode()).andExpect(status().isUnprocessableContent());
    }

    /** An overdue request belongs to the expiry job: "decline all" must not turn it into a 24h cooldown. */
    @Test
    void BR_PR_8_declineAll_leavesOverdueRequestsAlone() throws Exception {
        long overdue = TestPairing.sendTo(mvc, lan, khoa);
        clock.advance(TTL);

        mvc.perform(khoa.apply(post("/api/pair-requests/decline-all")).with(csrf()))
                .andExpect(jsonPath("$.declinedCount").value(0));

        assertThat(TestPairing.statusOf(jdbc, overdue)).isEqualTo("PENDING");
        TestPairing.send(mvc, lan, TestPairing.pairCode(mvc, khoa)).andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- BR-PR-15

    @Test
    void BR_PR_15_actingOnAnAcceptedRequest_saysAccepted() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);
        TestPairing.act(mvc, khoa, requestId, "accept").andExpect(status().isOk());

        expectNotPending(TestPairing.act(mvc, lan, requestId, "cancel"), WAS_ACCEPTED);
        expectNotPending(TestPairing.act(mvc, khoa, requestId, "decline"), WAS_ACCEPTED);
    }

    @Test
    void BR_PR_15_actingOnADeclinedRequest_saysDeclined() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);
        TestPairing.act(mvc, khoa, requestId, "decline").andExpect(status().isOk());

        expectNotPending(TestPairing.act(mvc, khoa, requestId, "accept"), WAS_DECLINED);
        expectNotPending(TestPairing.act(mvc, khoa, requestId, "decline"), WAS_DECLINED);
        expectNotPending(TestPairing.act(mvc, lan, requestId, "cancel"), WAS_DECLINED);
    }

    @Test
    void BR_PR_15_actingOnACancelledRequest_saysCancelled() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);
        TestPairing.act(mvc, lan, requestId, "cancel").andExpect(status().isOk());

        expectNotPending(TestPairing.act(mvc, khoa, requestId, "accept"), WAS_CANCELLED);
        expectNotPending(TestPairing.act(mvc, khoa, requestId, "decline"), WAS_CANCELLED);
        expectNotPending(TestPairing.act(mvc, lan, requestId, "cancel"), WAS_CANCELLED);
    }

    /**
     * Privacy: a request cancelled because its sender paired with someone else (BR-PR-10) is answered
     * byte for byte like one the sender cancelled (BR-PR-7), so the receiver never learns the sender
     * has a partner now.
     */
    @Test
    void BR_PR_15_cancelledBecauseTheSenderPaired_answeredExactlyLikeASenderCancel() throws Exception {
        Browser minh = TestPairing.register(mvc, "minh@mail.com", "Minh");
        Browser tu = TestPairing.register(mvc, "tu@mail.com", "Tú");
        long fromLan = TestPairing.sendTo(mvc, lan, khoa);
        long fromTu = TestPairing.sendTo(mvc, tu, khoa);
        long minhToLan = TestPairing.sendTo(mvc, minh, lan);
        TestPairing.act(mvc, lan, minhToLan, "accept").andExpect(status().isOk()); // cancels Lan → Khoa
        TestPairing.act(mvc, tu, fromTu, "cancel").andExpect(status().isOk());

        List<String> bodies = new ArrayList<>();
        for (long id : List.of(fromLan, fromTu)) {
            for (String action : List.of("accept", "decline")) {
                bodies.add(expectNotPending(TestPairing.act(mvc, khoa, id, action), WAS_CANCELLED)
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
            }
        }
        assertThat(bodies).containsOnly(bodies.getFirst());
    }

    /** Overdue counts as expired whether the job recorded it yet or not (BR-PR-8). */
    @Test
    void BR_PR_15_actingOnAnOverdueRequest_saysExpired_beforeAndAfterTheJob() throws Exception {
        long requestId = TestPairing.sendTo(mvc, lan, khoa);
        clock.advance(TTL);

        for (int run = 0; run < 2; run++) {
            expectNotPending(TestPairing.act(mvc, khoa, requestId, "accept"), HAS_EXPIRED);
            expectNotPending(TestPairing.act(mvc, khoa, requestId, "decline"), HAS_EXPIRED);
            expectNotPending(TestPairing.act(mvc, lan, requestId, "cancel"), HAS_EXPIRED);
            assertThat(expiryJob.expireOverdue()).isEqualTo(run == 0 ? 1 : 0);
        }
        assertThat(TestPairing.statusOf(jdbc, requestId)).isEqualTo("EXPIRED");
    }

    // ---------------------------------------------------------------- BR-PR-14

    @Test
    void BR_PR_14_noPairingResponseContainsTheOtherPersonsEmail() throws Exception {
        List<String> bodies = new ArrayList<>();
        MvcResult sent =
                TestPairing.send(mvc, lan, TestPairing.pairCode(mvc, khoa)).andReturn();
        long requestId = TestPairing.id(sent);
        bodies.add(sent.getResponse().getContentAsString());
        bodies.add(body(list(lan, "outgoing")));
        bodies.add(body(list(khoa, "incoming")));
        bodies.add(body(fetch(lan, requestId)));
        bodies.add(body(fetch(khoa, requestId)));
        bodies.add(body(TestPairing.act(mvc, khoa, requestId, "accept")));
        bodies.add(body(couple(lan)));
        bodies.add(body(couple(khoa)));

        assertThat(bodies).allSatisfy(b -> assertThat(b).doesNotContain("@mail.com"));
    }

    @Test
    void pairingEndpoints_needLogin() throws Exception {
        mvc.perform(get("/api/pair-requests").param("direction", "incoming")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/couples/current")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/pair-requests/1/accept").with(csrf())).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- BR-NT-3 (who is told what)

    @Test
    void BR_NT_3_send_notifiesTheReceiverOnly() throws Exception {
        TestPairing.sendTo(mvc, lan, khoa);

        assertThat(TestNotifications.typesOf(jdbc, id("khoa"))).containsExactly("PAIR_REQUEST_RECEIVED");
        assertThat(TestNotifications.contentsOf(jdbc, id("khoa"))).containsExactly("Lan gửi bạn lời mời ghép đôi.");
        assertThat(TestNotifications.typesOf(jdbc, id("lan"))).isEmpty();
    }

    /**
     * Khoa accepts Lan. Cancelled with it (BR-PR-10): Khoa's own request to Hoa, Minh's to Khoa, Vy's to Lan. Lan is
     * told she was accepted; Minh and Vy, third parties, that their request was cancelled, without the reason; Khoa
     * and Lan, who just paired, are not told about their own cancelled requests, nor is Hoa (receivers never are).
     */
    @Test
    void BR_NT_3_accept_notifiesTheSender_andThirdPartySenders_neverThePairedTwo() throws Exception {
        Browser hoa = TestPairing.register(mvc, "hoa@mail.com", "Hoa");
        Browser minh = TestPairing.register(mvc, "minh@mail.com", "Minh");
        Browser vy = TestPairing.register(mvc, "vy@mail.com", "Vy");
        long khoaToHoa = TestPairing.sendTo(mvc, khoa, hoa); // before anything reaches Khoa (BR-PR-3)
        long lanToKhoa = TestPairing.sendTo(mvc, lan, khoa);
        TestPairing.sendTo(mvc, minh, khoa);
        TestPairing.sendTo(mvc, vy, lan);

        TestPairing.act(mvc, khoa, lanToKhoa, "accept").andExpect(status().isOk());

        assertThat(TestPairing.statusOf(jdbc, khoaToHoa)).isEqualTo("CANCELLED");
        assertThat(TestNotifications.contentsOf(jdbc, id("lan")))
                .containsExactly("Vy gửi bạn lời mời ghép đôi.", "Khoa đã nhận lời ghép đôi với bạn.");
        assertThat(TestNotifications.typesOf(jdbc, id("khoa")))
                .containsExactly("PAIR_REQUEST_RECEIVED", "PAIR_REQUEST_RECEIVED");
        assertThat(TestNotifications.contentsOf(jdbc, id("minh")))
                .containsExactly("Lời mời ghép đôi gửi Khoa đã bị hủy.");
        assertThat(TestNotifications.contentsOf(jdbc, id("vy"))).containsExactly("Lời mời ghép đôi gửi Lan đã bị hủy.");
        assertThat(TestNotifications.typesOf(jdbc, id("hoa"))).containsExactly("PAIR_REQUEST_RECEIVED");
    }

    @Test
    void BR_NT_3_decline_notifiesTheSender() throws Exception {
        long request = TestPairing.sendTo(mvc, lan, khoa);

        TestPairing.act(mvc, khoa, request, "decline").andExpect(status().isOk());

        assertThat(TestNotifications.typesOf(jdbc, id("lan"))).containsExactly("PAIR_REQUEST_DECLINED");
        assertThat(TestNotifications.contentsOf(jdbc, id("lan")))
                .containsExactly("Khoa đã từ chối lời mời ghép đôi của bạn.");
    }

    @Test
    void BR_NT_3_declineAll_notifiesEachSenderOnce_butNotTheOwnerOfAnOverdueRequest() throws Exception {
        Browser minh = TestPairing.register(mvc, "minh@mail.com", "Minh");
        Browser tu = TestPairing.register(mvc, "tu@mail.com", "Tú");
        TestPairing.sendTo(mvc, tu, khoa);
        clock.advance(TTL); // Tú's request is overdue: the expiry job's, not "decline all"'s (BR-PR-8)
        TestPairing.sendTo(mvc, lan, khoa);
        TestPairing.sendTo(mvc, minh, khoa);

        mvc.perform(khoa.apply(post("/api/pair-requests/decline-all")).with(csrf()))
                .andExpect(jsonPath("$.declinedCount").value(2));

        assertThat(TestNotifications.contentsOf(jdbc, id("lan")))
                .containsExactly("Khoa đã từ chối lời mời ghép đôi của bạn.");
        assertThat(TestNotifications.contentsOf(jdbc, id("minh")))
                .containsExactly("Khoa đã từ chối lời mời ghép đôi của bạn.");
        assertThat(TestNotifications.typesOf(jdbc, id("tu"))).isEmpty();
    }

    @Test
    void BR_NT_3_senderCancels_nobodyIsNotified() throws Exception {
        long request = TestPairing.sendTo(mvc, lan, khoa);

        TestPairing.act(mvc, lan, request, "cancel").andExpect(status().isOk());

        assertThat(TestNotifications.typesOf(jdbc, id("lan"))).isEmpty();
        assertThat(TestNotifications.typesOf(jdbc, id("khoa"))).containsExactly("PAIR_REQUEST_RECEIVED");
    }

    @Test
    void BR_NT_3_expiry_notifiesTheSenderOnce_evenWhenTheJobRunsTwice() throws Exception {
        TestPairing.sendTo(mvc, lan, khoa);
        clock.advance(TTL);

        expiryJob.expireOverdue();
        expiryJob.expireOverdue();

        assertThat(TestNotifications.typesOf(jdbc, id("lan"))).containsExactly("PAIR_REQUEST_EXPIRED");
        assertThat(TestNotifications.contentsOf(jdbc, id("lan")))
                .containsExactly("Lời mời ghép đôi gửi Khoa đã hết hạn.");
    }

    /**
     * Accepting an overdue request (not yet recorded by the job) is refused and rolls back: nobody is told. Its
     * EXPIRED notification comes from the job only.
     */
    @Test
    void BR_NT_3_refusedAccept_rollsBack_andNotifiesNobody() throws Exception {
        long request = TestPairing.sendTo(mvc, lan, khoa);
        clock.advance(TTL);

        expectNotPending(TestPairing.act(mvc, khoa, request, "accept"), HAS_EXPIRED);

        assertThat(TestNotifications.typesOf(jdbc, id("lan"))).isEmpty();
    }

    private ResultActions fetch(Browser browser, long requestId) throws Exception {
        return mvc.perform(browser.apply(get("/api/pair-requests/" + requestId)));
    }

    private ResultActions list(Browser browser, String direction) throws Exception {
        return mvc.perform(browser.apply(get("/api/pair-requests")).param("direction", direction));
    }

    private ResultActions couple(Browser browser) throws Exception {
        return mvc.perform(browser.apply(get("/api/couples/current")));
    }

    /** BR-PR-15: 409 PAIR_REQUEST_NOT_PENDING with the text for the request's current status. */
    private static ResultActions expectNotPending(ResultActions actions, String message) throws Exception {
        return actions.andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAIR_REQUEST_NOT_PENDING"))
                .andExpect(jsonPath("$.message").value(message));
    }

    /** The id of {@code name}@mail.com. */
    private long id(String name) {
        return TestPairing.userId(jdbc, name + "@mail.com");
    }

    private static String body(ResultActions actions) throws Exception {
        return actions.andReturn().getResponse().getContentAsString();
    }

    private static List<Long> ids(MvcResult result) throws Exception {
        List<Number> ids = JsonPath.read(result.getResponse().getContentAsString(), "$.items[*].id");
        return ids.stream().map(Number::longValue).toList();
    }
}
