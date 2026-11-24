package com.project.lovesecret.auth;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestPairing;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** SPEC BR-PC-1…3 (the caller's pair code) and the BR-PR-13 switch on {@code PATCH /api/users/me}. */
@IntegrationTest
class PairCodeTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    MutableClock clock;

    private Browser khoa;

    @BeforeEach
    void signedIn() throws Exception {
        khoa = TestPairing.register(mvc, "khoa@mail.com", "Khoa");
    }

    @Test
    void BR_PC_1_codeHasTheFormat_andFiveChangesAreLeft() throws Exception {
        mvc.perform(khoa.apply(get("/api/users/me/pair-code")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pairCode").value(org.hamcrest.Matchers.matchesPattern("[2-9A-HJKMNP-Z]{8}")))
                .andExpect(jsonPath("$.remainingChangesToday").value(5));
    }

    @Test
    void BR_PC_2_regenerate_returnsANewCodeWithLocation() throws Exception {
        String old = TestPairing.pairCode(mvc, khoa);

        regenerate(khoa)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/users/me/pair-code"))
                .andExpect(jsonPath("$.pairCode").value(org.hamcrest.Matchers.not(old)))
                .andExpect(jsonPath("$.remainingChangesToday").value(4));
    }

    @Test
    void BR_PC_2_regenerateInvalidatesOldCodeImmediately() throws Exception {
        Browser lan = TestPairing.register(mvc, "lan@mail.com", "Lan");
        String old = TestPairing.pairCode(mvc, khoa);
        String fresh = JsonPath.read(regenerate(khoa).andReturn().getResponse().getContentAsString(), "$.pairCode");

        TestPairing.send(mvc, lan, old)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PAIR_REQUEST_REJECTED"));
        TestPairing.send(mvc, lan, fresh).andExpect(status().isCreated());
    }

    @Test
    void BR_PC_2_pendingRequestSurvivesCodeChange() throws Exception {
        Browser lan = TestPairing.register(mvc, "lan@mail.com", "Lan");
        long requestId = TestPairing.sendTo(mvc, lan, khoa);

        regenerate(khoa).andExpect(status().isCreated());

        mvc.perform(khoa.apply(get("/api/pair-requests").param("direction", "INCOMING")))
                .andExpect(jsonPath("$.items[0].id").value(requestId));
        TestPairing.act(mvc, khoa, requestId, "accept").andExpect(status().isOk());
    }

    @Test
    void BR_PC_3_sixthChangeSameDay_429() throws Exception {
        for (int i = 0; i < 5; i++) {
            regenerate(khoa).andExpect(status().isCreated());
        }
        String code = TestPairing.pairCode(mvc, khoa);

        regenerate(khoa)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("PAIR_CODE_CHANGE_DAILY_LIMIT"))
                .andExpect(jsonPath("$.message").value("Hôm nay bạn đã đổi mã đủ số lần. Hãy thử lại vào ngày mai."));
        assertThat(TestPairing.pairCode(mvc, khoa)).isEqualTo(code);
    }

    @Test
    void BR_PC_3_remainingChangesReported() throws Exception {
        regenerate(khoa);
        regenerate(khoa);

        mvc.perform(khoa.apply(get("/api/users/me/pair-code")))
                .andExpect(jsonPath("$.remainingChangesToday").value(3));
    }

    /** The day is the calendar day in Ho Chi Minh City: the limit resets exactly at 00:00 there. */
    @Test
    void BR_PC_3_limitResetsNextCalendarDayHcm() throws Exception {
        clock.set(LocalDateTime.of(2026, 11, 17, 23, 59, 59, 999_999_000));
        for (int i = 0; i < 5; i++) {
            regenerate(khoa).andExpect(status().isCreated());
        }
        regenerate(khoa).andExpect(status().isTooManyRequests());

        clock.advance(Duration.ofNanos(1_000)); // 18/11 00:00:00 HCM

        regenerate(khoa)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.remainingChangesToday").value(4));

        clock.advance(Duration.ofNanos(1_000)); // 18/11 00:00:00.000001 HCM
        regenerate(khoa)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.remainingChangesToday").value(3));
    }

    @Test
    void BR_PR_13_switchIsOnByDefault_andCanBeTurnedOff() throws Exception {
        mvc.perform(khoa.apply(get("/api/users/me")))
                .andExpect(jsonPath("$.acceptPairRequests").value(true));

        updateMe("acceptPairRequests", false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acceptPairRequests").value(false))
                .andExpect(jsonPath("$.displayName").value("Khoa"));
    }

    @Test
    void BR_AC_4_patchChangesOnlyTheFieldsSent() throws Exception {
        updateMe("acceptPairRequests", false);

        updateMe("displayName", "Khoa Nguyễn")
                .andExpect(jsonPath("$.displayName").value("Khoa Nguyễn"))
                .andExpect(jsonPath("$.acceptPairRequests").value(false));
    }

    @Test
    void BR_AC_4_emptyPatch_isRejected() throws Exception {
        mvc.perform(khoa.apply(patch("/api/users/me"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").value("Cần gửi ít nhất một thông tin để cập nhật."))
                .andExpect(jsonPath("$.fields").doesNotExist());
    }

    @Test
    void BR_AC_4_blankDisplayNameInAPatch_isStillRejected() throws Exception {
        updateMe("displayName", "  ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.displayName").value("Không được để trống."));
    }

    @Test
    void pairCodeEndpoints_needLogin() throws Exception {
        mvc.perform(get("/api/users/me/pair-code")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/users/me/pair-code").with(csrf())).andExpect(status().isUnauthorized());
    }

    private ResultActions regenerate(Browser browser) throws Exception {
        return mvc.perform(browser.apply(post("/api/users/me/pair-code")).with(csrf()));
    }

    private ResultActions updateMe(String field, Object value) throws Exception {
        return mvc.perform(khoa.apply(patch("/api/users/me"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(field, value)));
    }
}
