package com.project.lovesecret.pairing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.pairing.api.CoupleApi;
import com.project.lovesecret.pairing.api.CoupleState;
import com.project.lovesecret.pairing.api.CoupleView;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestPairing;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * SPEC 5 "Chức năng nào cần cặp đôi": the shared check every couple feature goes through, seen from
 * other modules through {@link CoupleApi}.
 */
@IntegrationTest
class CoupleAccessTest {

    @Autowired
    CoupleApi couples;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    TransactionTemplate transactions;

    @Test
    void coupleAccess_activeCouple_readAndWriteAllowed() throws Exception {
        TestPairing.Pair pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        long an = TestPairing.userId(jdbc, "an@mail.com");
        long binh = TestPairing.userId(jdbc, "binh@mail.com");

        CoupleView read = couples.read(an, clock.instant());
        CoupleView write = transactions.execute(s -> couples.lockForWrite(an, clock.instant()));

        assertThat(read).isEqualTo(new CoupleView(pair.coupleId(), an, binh, CoupleState.ACTIVE));
        assertThat(write).isEqualTo(read);
    }

    @Test
    void coupleAccess_notInCouple_403NotInCouple() {
        long single = TestPairing.insertUser(jdbc, "Một mình", clock.instant());

        assertThatThrownBy(() -> couples.read(single, clock.instant()))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.NOT_IN_COUPLE));
        assertThatThrownBy(() -> transactions.execute(s -> couples.lockForWrite(single, clock.instant())))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.NOT_IN_COUPLE));
    }

    @Test
    void BR_BR_2_pausedWrite_409_pausedRead_allowed() throws Exception {
        TestPairing.Pair pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        long an = TestPairing.userId(jdbc, "an@mail.com");
        TestPairing.pause(jdbc, pair.coupleId(), an, clock.instant());

        assertThatThrownBy(() -> transactions.execute(s -> couples.lockForWrite(an, clock.instant())))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.COUPLE_PAUSED));
        assertThat(couples.read(an, clock.instant()).state()).isEqualTo(CoupleState.PAUSED);
    }

    /** The share lock only means something while the caller's transaction holds it (DATA-MODEL §7). */
    @Test
    void lockForWrite_outsideTransaction_throws() throws Exception {
        TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        long an = TestPairing.userId(jdbc, "an@mail.com");

        assertThatThrownBy(() -> couples.lockForWrite(an, clock.instant()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    /** BR-BR-2, BR-SV-2: saving and unsaving is the one write allowed while PAUSED. */
    @Test
    void BR_BR_2_lockForSaving_acceptsActiveAndPaused() throws Exception {
        TestPairing.Pair pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        long an = TestPairing.userId(jdbc, "an@mail.com");
        long binh = TestPairing.userId(jdbc, "binh@mail.com");

        CoupleView active = transactions.execute(s -> couples.lockForSaving(an, clock.instant()));
        TestPairing.pause(jdbc, pair.coupleId(), binh, clock.instant());
        CoupleView paused = transactions.execute(s -> couples.lockForSaving(an, clock.instant()));

        assertThat(active).isEqualTo(new CoupleView(pair.coupleId(), an, binh, CoupleState.ACTIVE));
        assertThat(paused).isEqualTo(new CoupleView(pair.coupleId(), an, binh, CoupleState.PAUSED));
    }

    @Test
    void lockForSaving_notInCouple_403NotInCouple() {
        long single = TestPairing.insertUser(jdbc, "Một mình", clock.instant());

        assertThatThrownBy(() -> transactions.execute(s -> couples.lockForSaving(single, clock.instant())))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.NOT_IN_COUPLE));
    }

    @Test
    void lockForSaving_outsideTransaction_throws() throws Exception {
        TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        long an = TestPairing.userId(jdbc, "an@mail.com");

        assertThatThrownBy(() -> couples.lockForSaving(an, clock.instant()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
