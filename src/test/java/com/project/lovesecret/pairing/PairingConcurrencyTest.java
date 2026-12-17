package com.project.lovesecret.pairing;

import static org.assertj.core.api.Assertions.assertThat;

import com.project.lovesecret.auth.service.PairCodeService;
import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.pairing.repository.PairRequestRepository;
import com.project.lovesecret.pairing.service.PairRequestExpiryJob;
import com.project.lovesecret.pairing.service.PairRequestService;
import com.project.lovesecret.pairing.service.PairingNotifications;
import com.project.lovesecret.support.Concurrently;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestNotifications;
import com.project.lovesecret.support.TestPairing;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * SPEC §7.2 "Ghép đôi" on real MySQL. Each test starts the operations together, then checks the final
 * database state: it must look as if they had run one after another. A business refusal is recorded
 * by its code; any other exception (deadlock, SQL error) fails the test.
 *
 * <p>Users are inserted directly and services are called without HTTP, so many repetitions stay fast.
 */
@IntegrationTest
class PairingConcurrencyTest {

    private static final String OK = "OK";
    private static final Duration TTL = Duration.ofHours(72);

    @Autowired
    PairRequestService requests;

    @Autowired
    PairCodeService pairCodes;

    @Autowired
    PairRequestExpiryJob expiryJob;

    @Autowired
    PairRequestRepository requestRepository;

    @Autowired
    PairProperties pairProperties;

    @Autowired
    PairingNotifications pairingNotifications;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    /** 1. A→B and B→A at once: at most one request; the other sees it (BR-PR-3). */
    @RepeatedTest(5)
    void BR_PR_3_crossSends_createAtMostOneRequest() throws Exception {
        long a = user("A");
        long b = user("B");

        List<String> outcomes =
                Concurrently.run(outcome(() -> requests.send(a, code(b))), outcome(() -> requests.send(b, code(a))));

        assertThat(count("SELECT COUNT(*) FROM pair_request")).isEqualTo(1);
        assertThat(outcomes).containsExactlyInAnyOrder(OK, "INCOMING_PAIR_REQUESTS_PENDING");
    }

    /** 2. C accepts the requests of A and B at once: one couple, C in it once. */
    @RepeatedTest(5)
    void BR_PR_11_receiverAcceptsTwoAtOnce_oneCouple() throws Exception {
        long a = user("A");
        long b = user("B");
        long c = user("C");
        long fromA = sent(a, c);
        long fromB = sent(b, c);

        List<String> outcomes =
                Concurrently.run(outcome(() -> requests.accept(c, fromA)), outcome(() -> requests.accept(c, fromB)));

        assertThat(outcomes).containsExactlyInAnyOrder(OK, "ALREADY_PAIRED");
        assertThat(count("SELECT COUNT(*) FROM couple")).isEqualTo(1);
        assertThat(List.of(status(fromA), status(fromB))).containsExactlyInAnyOrder("ACCEPTED", "CANCELLED");
        assertCoupleMembersAgree();
    }

    /**
     * 3. Accept while the sender cancels: exactly one of the two happens. The loser's message names
     * what the winner did (BR-PR-15), read after the change committed, not from an older snapshot.
     */
    @RepeatedTest(5)
    void BR_PR_11_acceptWhileSenderCancels_oneOutcome() throws Exception {
        long a = user("A");
        long b = user("B");
        long request = sent(a, b);

        List<String> outcomes = Concurrently.run(
                outcomeWithMessage(() -> requests.accept(b, request)),
                outcomeWithMessage(() -> requests.cancel(a, request)));

        if (status(request).equals("ACCEPTED")) {
            assertThat(outcomes).containsExactly(OK, "PAIR_REQUEST_NOT_PENDING: Lời mời này đã được đồng ý.");
            assertThat(count("SELECT COUNT(*) FROM couple")).isEqualTo(1);
            assertThat(types(a)).containsExactly("PAIR_REQUEST_ACCEPTED"); // BR-NT-3: only the winner's notification
        } else {
            assertThat(status(request)).isEqualTo("CANCELLED");
            assertThat(outcomes).containsExactly("PAIR_REQUEST_NOT_PENDING: Lời mời này đã bị hủy.", OK);
            assertThat(count("SELECT COUNT(*) FROM couple")).isZero();
            assertThat(types(a)).isEmpty(); // the rolled-back acceptance left no notification
        }
        assertCoupleMembersAgree();
    }

    /**
     * 4. Accept while the expiry job runs, with the clock right at the deadline (one microsecond
     * before, and exactly on it): ACCEPTED with a couple, or EXPIRED without one, never both.
     */
    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 1})
    void BR_PR_8_acceptWhileExpiryJobRuns_oneOutcome(long microsFromDeadline) throws Exception {
        for (int round = 0; round < 3; round++) {
            long a = user("A");
            long b = user("B");
            long request = sent(a, b);
            clock.advance(TTL.plusNanos(microsFromDeadline * 1_000));

            Concurrently.run(outcome(() -> requests.accept(b, request)), outcome(() -> {
                expiryJob.expireOverdue();
                return null;
            }));

            String status = status(request);
            assertThat(status).isIn("ACCEPTED", "EXPIRED");
            int couples = count("SELECT COUNT(*) FROM couple WHERE ? IN (user1_id, user2_id)", a);
            assertThat(couples).isEqualTo(status.equals("ACCEPTED") ? 1 : 0);
            assertThat(status).isEqualTo(microsFromDeadline < 0 ? "ACCEPTED" : "EXPIRED"); // derived, not raced
            assertThat(types(a)).containsExactly("PAIR_REQUEST_" + status); // BR-NT-3: one, the winner's
            clock.reset();
        }
    }

    /**
     * 4b. The real race: "accept" still sees the request alive (its now is 1µs before the deadline) while
     * the job already sees it overdue (its own clock, 1µs after), so both target the same row and only
     * {@code status = 'PENDING'} decides. Exactly one wins; the loser changes nothing.
     */
    @RepeatedTest(5)
    void BR_PR_8_acceptAndExpiryBothSeeTheirSide_oneWins() throws Exception {
        long a = user("A");
        long b = user("B");
        long request = sent(a, b);
        Instant deadline = clock.instant().plus(TTL);
        clock.setInstant(deadline.minusNanos(1_000));
        PairRequestExpiryJob lateJob = new PairRequestExpiryJob(
                requestRepository,
                pairProperties,
                transactions,
                pairingNotifications,
                Clock.fixed(deadline.plusNanos(1_000), clock.getZone()));

        List<String> outcomes = Concurrently.run(
                outcome(() -> requests.accept(b, request)), () -> String.valueOf(lateJob.expireOverdue()));

        String status = status(request);
        assertThat(status).isIn("ACCEPTED", "EXPIRED");
        if (status.equals("ACCEPTED")) {
            assertThat(outcomes).containsExactly(OK, "0");
            assertThat(count("SELECT COUNT(*) FROM couple")).isEqualTo(1);
        } else {
            assertThat(outcomes).containsExactly("PAIR_REQUEST_NOT_PENDING", "1");
            assertThat(count("SELECT COUNT(*) FROM couple")).isZero();
        }
        assertThat(types(a)).containsExactly("PAIR_REQUEST_" + status); // BR-NT-3: never both
        assertCoupleMembersAgree();
    }

    /** 5. A→C pending, B→A pending; A accepts B while C accepts A: A ends in exactly one couple. */
    @RepeatedTest(5)
    void BR_PR_11_senderJustPaired_endsInOneCouple() throws Exception {
        long a = user("A");
        long b = user("B");
        long c = user("C");
        long aToC = sent(a, c);
        long bToA = TestPairing.insertPendingRequest(jdbc, b, a, clock.instant()); // arrived after A sent

        List<String> outcomes =
                Concurrently.run(outcome(() -> requests.accept(a, bToA)), outcome(() -> requests.accept(c, aToC)));

        // C first: A is paired as a receiver (ALREADY_PAIRED); A first: C's sender is taken (NOT_PENDING)
        assertThat(outcomes).containsOnlyOnce(OK);
        assertThat(outcomes).filteredOn(o -> !o.equals(OK)).first().isIn("PAIR_REQUEST_NOT_PENDING", "ALREADY_PAIRED");
        assertThat(count("SELECT COUNT(*) FROM couple WHERE ? IN (user1_id, user2_id)", a))
                .isEqualTo(1);
        assertThat(List.of(status(aToC), status(bToA))).containsExactlyInAnyOrder("ACCEPTED", "CANCELLED");
        assertCoupleMembersAgree();
        if (status(aToC).equals("ACCEPTED")) { // C first: B, a third party for A and C, is told (BR-NT-3)
            assertThat(types(a)).containsExactly("PAIR_REQUEST_ACCEPTED");
            assertThat(types(b)).containsExactly("PAIR_REQUEST_CANCELLED");
        } else { // A first: A's own request to C is cancelled, and A just paired, so nobody is told
            assertThat(types(a)).isEmpty();
            assertThat(types(b)).containsExactly("PAIR_REQUEST_ACCEPTED");
        }
    }

    /**
     * 6. B changes code while A sends with the old one: the request exists only if it was sent before
     * the change (both lock B's row and queue), otherwise BR-PR-5. B's code changes in both cases.
     *
     * <p>Limitation: both final states are legal, so this checks the outcome is one of them and that
     * nothing breaks; it cannot observe the order in which the two transactions committed.
     */
    @RepeatedTest(5)
    void BR_PR_5_codeChangedWhileSendingWithOldCode_oneOfTwoOutcomes() throws Exception {
        long a = user("A");
        long b = user("B");
        String oldCode = code(b);

        List<String> outcomes =
                Concurrently.run(outcome(() -> requests.send(a, oldCode)), outcome(() -> pairCodes.regenerate(b)));

        assertThat(outcomes.get(1)).isEqualTo(OK);
        assertThat(code(b)).isNotEqualTo(oldCode);
        int created = count("SELECT COUNT(*) FROM pair_request");
        assertThat(outcomes.get(0)).isEqualTo(created == 1 ? OK : "PAIR_REQUEST_REJECTED");
    }

    /** 7. 15 sends at once: exactly 10 counted, the other 5 get 429 (BR-PR-6). */
    @Test
    void BR_PR_6_fifteenParallelSends_exactlyTenCounted() throws Exception {
        long a = user("A");
        List<String> codes =
                IntStream.range(0, 15).mapToObj(i -> TestPairing.unusedCode()).toList();

        List<String> outcomes = Concurrently.runAll(codes.stream()
                .map(code -> outcome(() -> requests.send(a, code)))
                .toList());

        assertThat(outcomes.stream().filter("PAIR_REQUEST_REJECTED"::equals).count())
                .isEqualTo(10);
        assertThat(outcomes.stream().filter("PAIR_REQUEST_DAILY_LIMIT"::equals).count())
                .isEqualTo(5);
        assertThat(count("SELECT used FROM daily_quota WHERE user_id = ?", a)).isEqualTo(10);
    }

    /** 8. 7 code changes at once: exactly 5 succeed (BR-PC-3), the final code is valid and unique. */
    @Test
    void BR_PC_3_sevenParallelChanges_exactlyFiveSucceed() throws Exception {
        long a = user("A");
        user("B");

        List<String> outcomes = Concurrently.repeat(7, outcome(() -> pairCodes.regenerate(a)));

        assertThat(outcomes.stream().filter(OK::equals).count()).isEqualTo(5);
        assertThat(outcomes.stream()
                        .filter("PAIR_CODE_CHANGE_DAILY_LIMIT"::equals)
                        .count())
                .isEqualTo(2);
        assertThat(code(a)).matches("[2-9A-HJKMNP-Z]{8}");
        assertThat(count("SELECT COUNT(DISTINCT pair_code) FROM users")).isEqualTo(2);
    }

    /** 9. "Decline all" while one of those requests is accepted: never ACCEPTED and DECLINED mixed. */
    @RepeatedTest(5)
    void BR_PR_10_declineAllWhileAcceptingOne_consistent() throws Exception {
        long me = user("Me");
        long a = user("A");
        long b = user("B");
        long c = user("C");
        long fromA = sent(a, me);
        long fromB = sent(b, me);
        long fromC = sent(c, me);

        List<String> outcomes =
                Concurrently.run(outcome(() -> requests.accept(me, fromB)), outcome(() -> requests.declineAll(me)));

        List<String> statuses = List.of(status(fromA), status(fromB), status(fromC));
        if (outcomes.get(0).equals(OK)) {
            assertThat(statuses).containsExactly("CANCELLED", "ACCEPTED", "CANCELLED");
            assertThat(count("SELECT COUNT(*) FROM couple")).isEqualTo(1);
        } else {
            assertThat(outcomes.get(0)).isEqualTo("PAIR_REQUEST_NOT_PENDING");
            assertThat(statuses).containsOnly("DECLINED");
            assertThat(count("SELECT COUNT(*) FROM couple")).isZero();
        }
        assertThat(outcomes.get(1)).isEqualTo(OK);
        // BR-NT-3: each sender is told exactly what happened to their request, once
        assertThat(List.of(types(a), types(b), types(c)))
                .containsExactly(
                        List.of("PAIR_REQUEST_" + statuses.get(0)),
                        List.of("PAIR_REQUEST_" + statuses.get(1)),
                        List.of("PAIR_REQUEST_" + statuses.get(2)));
    }

    /**
     * 9b. "Decline all" while one sender cancels their request: each request ends DECLINED or CANCELLED, and its
     * sender is told "declined" exactly when it ended DECLINED (BR-NT-3), never for a request cancelled first.
     */
    @RepeatedTest(5)
    void BR_NT_3_declineAllWhileASenderCancels_toldOnlyWhatHappened() throws Exception {
        long me = user("Me");
        long a = user("A");
        long b = user("B");
        long fromA = sent(a, me);
        long fromB = sent(b, me);

        List<String> outcomes =
                Concurrently.run(outcome(() -> requests.declineAll(me)), outcome(() -> requests.cancel(a, fromA)));

        assertThat(status(fromB)).isEqualTo("DECLINED");
        assertThat(types(b)).containsExactly("PAIR_REQUEST_DECLINED");
        if (status(fromA).equals("CANCELLED")) {
            assertThat(outcomes.get(1)).isEqualTo(OK);
            assertThat(types(a)).isEmpty();
        } else {
            assertThat(status(fromA)).isEqualTo("DECLINED");
            assertThat(outcomes.get(1)).isEqualTo("PAIR_REQUEST_NOT_PENDING");
            assertThat(types(a)).containsExactly("PAIR_REQUEST_DECLINED");
        }
        assertThat(outcomes.get(0)).isEqualTo(OK);
    }

    /**
     * 10. Two acceptances cancelling the same third request: X→Y, then T→X, then W→T; Y accepts X while T accepts
     * W, and both cancel T→X. With the foreign key of V12 the notification to T (a third party for Y and X) took a
     * shared lock on T's users row, held by T's own acceptance, which waited for the T→X row held by Y's: a deadlock
     * (DATA-MODEL §3.15). Since V16 inserting a notification locks no users row, so both succeed.
     */
    @RepeatedTest(10)
    void BR_NT_3_twoAcceptancesCancellingTheSameRequest_bothSucceed() throws Exception {
        long x = user("X");
        long y = user("Y");
        long t = user("T");
        long w = user("W");
        long xToY = sent(x, y);
        long tToX = sent(t, x);
        long wToT = sent(w, t);

        List<String> outcomes =
                Concurrently.run(outcome(() -> requests.accept(y, xToY)), outcome(() -> requests.accept(t, wToT)));

        assertThat(outcomes).containsExactly(OK, OK);
        assertThat(status(tToX)).isEqualTo("CANCELLED");
        assertThat(count("SELECT COUNT(*) FROM couple")).isEqualTo(2);
        assertCoupleMembersAgree();
        assertThat(types(x)).containsExactly("PAIR_REQUEST_RECEIVED", "PAIR_REQUEST_ACCEPTED");
        assertThat(types(w)).containsExactly("PAIR_REQUEST_ACCEPTED");
        // Whichever acceptance cancelled T→X decides: Y's tells T (a third party for it), T's own does not.
        assertThat(types(t))
                .isIn(List.of("PAIR_REQUEST_RECEIVED"), List.of("PAIR_REQUEST_RECEIVED", "PAIR_REQUEST_CANCELLED"));
    }

    // ---------------------------------------------------------------- helpers

    private long user(String name) {
        return TestPairing.insertUser(jdbc, name, clock.instant());
    }

    private String code(long userId) {
        return TestPairing.pairCodeOf(jdbc, userId);
    }

    /** A request sent through the service (so every rule applied); returns its id. */
    private long sent(long sender, long receiver) {
        return requests.send(sender, code(receiver)).id();
    }

    private List<String> types(long userId) {
        return TestNotifications.typesOf(jdbc, userId);
    }

    private String status(long requestId) {
        return TestPairing.statusOf(jdbc, requestId);
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    /** Every couple's two members point at it, and nobody points at a couple they are not in. */
    private void assertCoupleMembersAgree() {
        assertThat(count("""
                        SELECT COUNT(*) FROM users u
                        LEFT JOIN couple c ON c.id = u.current_couple_id
                        WHERE u.current_couple_id IS NOT NULL AND u.id NOT IN (c.user1_id, c.user2_id)
                        """)).isZero();
        assertThat(count("""
                        SELECT COUNT(*) FROM couple c
                        WHERE (SELECT COUNT(*) FROM users u WHERE u.current_couple_id = c.id) <> 2
                        """)).isZero();
    }

    /** Runs {@code action}; {@value #OK} on success, the error code on a business refusal. */
    private static Callable<String> outcome(Callable<?> action) {
        return () -> {
            try {
                action.call();
                return OK;
            } catch (BusinessException refused) {
                return refused.errorCode().name();
            }
        };
    }

    /** Like {@link #outcome}, with the message: {@code "CODE: message"}. */
    private static Callable<String> outcomeWithMessage(Callable<?> action) {
        return () -> {
            try {
                action.call();
                return OK;
            } catch (BusinessException refused) {
                return refused.errorCode().name() + ": " + refused.getMessage();
            }
        };
    }
}
