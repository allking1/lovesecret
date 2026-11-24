package com.project.lovesecret.auth;

import static com.project.lovesecret.support.TestAccounts.PASSWORD;
import static com.project.lovesecret.support.TestAccounts.loginRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts;
import com.project.lovesecret.support.TestAccounts.Browser;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** SPEC BR-AC-1 (login) and BR-AC-5 (lockout): {@code POST /api/sessions}. */
@IntegrationTest
class LoginLockoutTest {

    private static final String EMAIL = "an@mail.com";
    private static final String WRONG = "sai-mat-khau";

    @Autowired
    MockMvc mvc;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void account() throws Exception {
        TestAccounts.register(mvc, EMAIL);
    }

    @Test
    void BR_AC_1_loginWithEmailAndPassword_startsASession() throws Exception {
        Browser browser = TestAccounts.login(mvc, " An@Mail.com ", PASSWORD, false);

        assertThat(browser.result().getResponse().getStatus()).isEqualTo(201);
        assertThat(browser.result().getResponse().getHeader("Location")).isNull(); // a session cannot be read back
        mvc.perform(get("/api/users/me").session(browser.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(EMAIL));
    }

    @Test
    void BR_AC_5_unknownEmailAndWrongPassword_getTheSameAnswer() throws Exception {
        MvcResult unknown = mvc.perform(loginRequest("nobody@mail.com", PASSWORD, false))
                .andExpect(status().isUnauthorized())
                .andReturn();
        MvcResult wrong = mvc.perform(loginRequest(EMAIL, WRONG, false))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(unknown.getResponse().getContentAsString())
                .isEqualTo(wrong.getResponse().getContentAsString())
                .contains("\"code\":\"BAD_CREDENTIALS\"")
                .contains("Email hoặc mật khẩu không đúng.");
    }

    @Test
    void BR_AC_5_fifthConsecutiveFailure_locks() throws Exception {
        failTimes(4);

        mvc.perform(loginRequest(EMAIL, WRONG, false))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("LOGIN_LOCKED"))
                .andExpect(jsonPath("$.message").value("Bạn đã nhập sai quá nhiều lần. Hãy thử lại sau 15 phút."));
    }

    @Test
    void BR_AC_5_correctPasswordWhileLocked_isStillLocked() throws Exception {
        failTimes(5);
        clock.advance(Duration.ofMinutes(10));

        mvc.perform(loginRequest(EMAIL, PASSWORD, false))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Bạn đã nhập sai quá nhiều lần. Hãy thử lại sau 5 phút."));
    }

    @Test
    void BR_AC_5_attemptsWhileLocked_neitherCountNorExtendTheLock() throws Exception {
        failTimes(5);
        Object lockedUntil = jdbc.queryForObject("SELECT locked_until FROM users", Object.class);

        failTimes(3);

        assertThat(jdbc.queryForObject("SELECT locked_until FROM users", Object.class))
                .isEqualTo(lockedUntil);
        assertThat(jdbc.queryForObject("SELECT failed_login_count FROM users", Integer.class))
                .isZero();
    }

    @Test
    void BR_AC_5_unlocksExactlyWhenLockoutEnds() throws Exception {
        failTimes(5);

        clock.advance(Duration.ofMinutes(15).minusNanos(1_000));
        mvc.perform(loginRequest(EMAIL, PASSWORD, false)).andExpect(status().isTooManyRequests());

        clock.advance(Duration.ofNanos(1_000));
        mvc.perform(loginRequest(EMAIL, PASSWORD, false)).andExpect(status().isCreated());
    }

    @Test
    void BR_AC_5_successResetsTheCount() throws Exception {
        failTimes(4);
        mvc.perform(loginRequest(EMAIL, PASSWORD, false)).andExpect(status().isCreated());

        failTimes(4);

        mvc.perform(loginRequest(EMAIL, PASSWORD, false)).andExpect(status().isCreated());
    }

    @Test
    void BR_AC_5_passwordOver72Bytes_countsAsAWrongPassword() throws Exception {
        mvc.perform(loginRequest(EMAIL, "ệ".repeat(40), false))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
        assertThat(jdbc.queryForObject("SELECT failed_login_count FROM users", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void BR_AC_1_blankFields_areValidationErrors() throws Exception {
        mvc.perform(loginRequest(" ", "", false))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.email").exists())
                .andExpect(jsonPath("$.fields.password").exists());
    }

    private void failTimes(int times) throws Exception {
        for (int i = 0; i < times; i++) {
            mvc.perform(loginRequest(EMAIL, WRONG, false));
        }
    }
}
