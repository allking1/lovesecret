package com.project.lovesecret.auth;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.PASSWORD;
import static com.project.lovesecret.support.TestAccounts.REMEMBER_COOKIE;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.lovesecret.auth.service.RememberMeService;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts;
import com.project.lovesecret.support.TestAccounts.Browser;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * SPEC BR-AC-6: a browser that chose "remember me" is signed in again when its session is gone.
 * "Session gone" is simulated by sending only the cookie, as after a 30-minute idle timeout.
 */
@IntegrationTest
class RememberMeTest {

    private static final String EMAIL = "an@mail.com";

    @Autowired
    MockMvc mvc;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    RememberMeService rememberMeService;

    @Test
    void BR_AC_6_restoresLoginWhenTheSessionIsGone() throws Exception {
        Cookie cookie = TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true).rememberCookie();
        assertThat(cookie).isNotNull();
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getMaxAge()).isEqualTo((int) Duration.ofDays(30).toSeconds());

        MvcResult result = mvc.perform(get("/api/users/me").cookie(cookie))
                .andExpect(status().isOk())
                .andReturn();

        // A new session was started, so the next requests do not need the cookie again.
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        mvc.perform(get("/api/users/me").session(session)).andExpect(status().isOk());
    }

    @Test
    void BR_AC_6_notIssuedWithoutRememberMe() throws Exception {
        Browser browser = TestAccounts.register(mvc, EMAIL, PASSWORD, "An", false);

        assertThat(browser.rememberCookie()).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM remember_me_token", Integer.class))
                .isZero();
    }

    @Test
    void BR_AC_6_tokenRotatesOnEveryUse_seriesStays() throws Exception {
        Cookie first = TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true).rememberCookie();

        Cookie second = useCookie(first);

        assertThat(second).isNotNull();
        assertThat(second.getValue()).isNotEqualTo(first.getValue());
        assertThat(series(second)).isEqualTo(series(first));
        String stored = jdbc.queryForObject("SELECT token_hash FROM remember_me_token", String.class);
        assertThat(stored).hasSize(64).doesNotContain(token(second));
    }

    /** Two tabs sending the same token moments apart: the second is not mistaken for a thief. */
    @Test
    void BR_AC_6_replacedTokenWithinGrace_stillSignsIn_withoutRotatingAgain() throws Exception {
        Cookie first = TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true).rememberCookie();
        useCookie(first);
        clock.advance(Duration.ofSeconds(59));

        mvc.perform(get("/api/users/me").cookie(first))
                .andExpect(status().isOk())
                .andExpect(cookie().doesNotExist(REMEMBER_COOKIE));
    }

    /** An old token presented after the grace period means someone else has used it: revoke everything. */
    @Test
    void BR_AC_6_reusedTokenAfterGrace_revokesAllSessionsAndTokens() throws Exception {
        Browser browser = TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true);
        Browser laptop = TestAccounts.login(mvc, EMAIL, PASSWORD, true);
        Cookie current = useCookie(browser.rememberCookie());
        clock.advance(Duration.ofMinutes(2));

        mvc.perform(get("/api/users/me").cookie(browser.rememberCookie()))
                .andExpect(status().isUnauthorized())
                .andExpect(cookie().maxAge(REMEMBER_COOKIE, 0));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM remember_me_token", Integer.class))
                .isZero();
        mvc.perform(get("/api/users/me").cookie(current)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users/me").session(laptop.session())).andExpect(status().isUnauthorized());
    }

    @Test
    void BR_AC_6_expiresAfter30DaysWithoutUse() throws Exception {
        Cookie cookie = TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true).rememberCookie();

        clock.advance(Duration.ofDays(30));

        mvc.perform(get("/api/users/me").cookie(cookie))
                .andExpect(status().isUnauthorized())
                .andExpect(cookie().maxAge(REMEMBER_COOKIE, 0));
    }

    @Test
    void BR_AC_6_eachUseExtendsTheLifetime() throws Exception {
        Cookie cookie = TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true).rememberCookie();
        clock.advance(Duration.ofDays(20));
        Cookie rotated = useCookie(cookie);

        clock.advance(Duration.ofDays(20));

        mvc.perform(get("/api/users/me").cookie(rotated)).andExpect(status().isOk());
    }

    @Test
    void BR_AC_6_garbageCookie_isIgnoredAndCleared() throws Exception {
        mvc.perform(get("/api/users/me").cookie(new Cookie(REMEMBER_COOKIE, "not:valid")))
                .andExpect(status().isUnauthorized())
                .andExpect(cookie().maxAge(REMEMBER_COOKIE, 0));
    }

    /** Another account signing in on the same browser replaces the previous account's token. */
    @Test
    void BR_AC_6_signingInAgain_forgetsThePreviousToken() throws Exception {
        Cookie anCookie =
                TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true).rememberCookie();
        TestAccounts.register(mvc, "binh@mail.com");

        MvcResult result = mvc.perform(TestAccounts.loginRequest("binh@mail.com", PASSWORD, false)
                        .cookie(anCookie))
                .andExpect(status().isCreated())
                .andExpect(cookie().maxAge(REMEMBER_COOKIE, 0))
                .andReturn();

        assertThat(result.getResponse().getCookie(REMEMBER_COOKIE)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM remember_me_token", Integer.class))
                .isZero();
    }

    @Test
    void BR_AC_6_rememberMeIsOnWhenTheFieldIsMissing() throws Exception {
        TestAccounts.register(mvc, EMAIL);

        mvc.perform(post("/api/sessions")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("email", EMAIL, "password", PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(cookie().exists(REMEMBER_COOKIE));
    }

    /** HttpOnly: JavaScript (hence an XSS bug) cannot read it. SameSite=Lax: not sent by cross-site POSTs. */
    @Test
    void BR_AC_6_cookieFlags() throws Exception {
        MvcResult result =
                TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true).result();

        String header = result.getResponse().getHeaders("Set-Cookie").stream()
                .filter(h -> h.startsWith(REMEMBER_COOKIE + "="))
                .reduce((first, second) -> second)
                .orElseThrow();
        assertThat(header).contains("HttpOnly", "SameSite=Lax", "Path=/", "Max-Age=2592000");
    }

    @Test
    void BR_AC_6_replacedTokenExactlyAtTheGraceLimit_isTreatedAsReuse() throws Exception {
        Cookie first = TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true).rememberCookie();
        useCookie(first);
        clock.advance(Duration.ofMinutes(1));

        mvc.perform(get("/api/users/me").cookie(first)).andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM remember_me_token", Integer.class))
                .isZero();
    }

    @Test
    void BR_AC_6_stillValidJustBefore30Days() throws Exception {
        Cookie cookie = TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true).rememberCookie();

        clock.advance(Duration.ofDays(30).minusNanos(1_000));

        mvc.perform(get("/api/users/me").cookie(cookie)).andExpect(status().isOk());
    }

    /**
     * Login checks the password and issues the token in two transactions. If the password changed in
     * between, the token must not be issued: it would outlive the change (DATA-MODEL §3.16).
     */
    @Test
    void BR_AC_4_tokenIsNotIssuedWhenThePasswordChangedSinceLogin() {
        // given an account whose password changed after a login read version 0
        jdbc.update("INSERT INTO users (email, password_hash, display_name, pair_code, created_at) "
                + "VALUES ('an@mail.com', '{noop}x', 'An', 'AAAAAAAA', NOW(6))");
        long userId = jdbc.queryForObject("SELECT id FROM users", Long.class);
        jdbc.update("UPDATE users SET credentials_version = 1");

        assertThat(rememberMeService.issue(userId, 0)).isEmpty();
        assertThat(rememberMeService.issue(userId, 1)).isPresent();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM remember_me_token", Integer.class))
                .isEqualTo(1);
    }

    /** Pages and assets never restore a login: only API calls do (no token rotation per image). */
    @Test
    void BR_AC_6_staticFilesDoNotUseTheCookie() throws Exception {
        Cookie cookie = TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true).rememberCookie();

        MvcResult result = mvc.perform(get("/index.html").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(cookie().doesNotExist(REMEMBER_COOKIE))
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    private Cookie useCookie(Cookie cookie) throws Exception {
        return mvc.perform(get("/api/users/me").cookie(cookie))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getCookie(REMEMBER_COOKIE);
    }

    private static String series(Cookie cookie) {
        return cookie.getValue().substring(0, cookie.getValue().indexOf(':'));
    }

    private static String token(Cookie cookie) {
        return cookie.getValue().substring(cookie.getValue().indexOf(':') + 1);
    }
}
