package com.project.lovesecret.pairing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.project.lovesecret.common.error.BusinessException;
import com.project.lovesecret.common.error.ErrorCode;
import com.project.lovesecret.pairing.entity.CoupleStatus;
import com.project.lovesecret.pairing.service.AccessMode;
import com.project.lovesecret.pairing.service.CoupleAccessService;
import com.project.lovesecret.pairing.service.CoupleContext;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestPairing;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** SPEC 5 "Chức năng nào cần cặp đôi": the shared check every couple feature goes through. */
@IntegrationTest
class CoupleAccessTest {

    @Autowired
    CoupleAccessService access;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Test
    void coupleAccess_activeCouple_readAndWriteAllowed() throws Exception {
        TestPairing.Pair pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        long an = TestPairing.userId(jdbc, "an@mail.com");
        long binh = TestPairing.userId(jdbc, "binh@mail.com");

        CoupleContext context = access.require(an, AccessMode.WRITE, clock.instant());

        assertThat(context.coupleId()).isEqualTo(pair.coupleId());
        assertThat(context.partnerId()).isEqualTo(binh);
        assertThat(context.status()).isEqualTo(CoupleStatus.ACTIVE);
    }

    @Test
    void coupleAccess_notInCouple_403NotInCouple() {
        long single = TestPairing.insertUser(jdbc, "Một mình", clock.instant());

        assertThatThrownBy(() -> access.require(single, AccessMode.READ, clock.instant()))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.NOT_IN_COUPLE));
    }

    @Test
    void coupleAccess_pausedWrite_409_pausedRead_allowed() throws Exception {
        TestPairing.Pair pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        long an = TestPairing.userId(jdbc, "an@mail.com");
        jdbc.update(
                "UPDATE couple SET status = 'PAUSED', paused_at = ?, paused_by_id = ? WHERE id = ?",
                TestPairing.utc(clock.instant()),
                an,
                pair.coupleId());

        assertThatThrownBy(() -> access.require(an, AccessMode.WRITE, clock.instant()))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.COUPLE_PAUSED));
        assertThat(access.require(an, AccessMode.READ, clock.instant()).status())
                .isEqualTo(CoupleStatus.PAUSED);
    }
}
