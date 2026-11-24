package com.project.lovesecret.auth;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.PASSWORD;
import static com.project.lovesecret.support.TestAccounts.json;
import static com.project.lovesecret.support.TestAccounts.loginRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.project.lovesecret.support.Concurrently;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.TestAccounts;
import com.project.lovesecret.support.TestAccounts.Browser;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Concurrent account operations against real MySQL (DATA-MODEL §3.16). Each test lets requests
 * overlap and then checks the database, which must look as if they had run one after another.
 */
@IntegrationTest
class AuthConcurrencyTest {

    private static final String EMAIL = "an@mail.com";
    private static final String WRONG = "sai-mat-khau";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    /** Both pass the "already exists?" check; UNIQUE lets exactly one insert win, the other gets 409. */
    @Test
    void BR_AC_1_concurrentRegistrationsWithSameEmail_createOne_otherGets409() throws Exception {
        List<Integer> statuses = Concurrently.repeat(
                4,
                () -> mvc.perform(post("/api/users")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(
                                        "email",
                                        EMAIL,
                                        "password",
                                        PASSWORD,
                                        "displayName",
                                        "An",
                                        "rememberMe",
                                        false)))
                        .andReturn()
                        .getResponse()
                        .getStatus());

        assertThat(statuses).containsOnlyOnce(201).filteredOn(s -> s != 201).containsOnly(409);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class))
                .isEqualTo(1);
    }

    /** Failures queue on the row lock, so none is lost: 4 parallel failures leave the count at exactly 4. */
    @Test
    void BR_AC_5_concurrentFailures_areCountedExactly() throws Exception {
        TestAccounts.register(mvc, EMAIL);

        List<Integer> statuses = Concurrently.repeat(
                4,
                () -> mvc.perform(loginRequest(EMAIL, WRONG, false))
                        .andReturn()
                        .getResponse()
                        .getStatus());

        assertThat(statuses).containsOnly(401);
        assertThat(failedCount()).isEqualTo(4);
    }

    /** Ten parallel guesses cannot get more than five tries: the fifth locks, the rest see the lock. */
    @Test
    void BR_AC_5_parallelGuesses_lockAfterFiveTries() throws Exception {
        TestAccounts.register(mvc, EMAIL);

        List<Integer> statuses = Concurrently.repeat(
                10,
                () -> mvc.perform(loginRequest(EMAIL, WRONG, false))
                        .andReturn()
                        .getResponse()
                        .getStatus());

        assertThat(statuses.stream().filter(s -> s == 401).count()).isEqualTo(4);
        assertThat(statuses.stream().filter(s -> s == 429).count()).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT locked_until IS NOT NULL FROM users", Boolean.class))
                .isTrue();
    }

    /**
     * Renaming writes back the whole row; without the row lock it would overwrite the failure counter
     * with a stale value even though it only changes the name.
     *
     * <p>Limitation: this is a statistical test. It reliably fails without the lock only when the
     * requests really interleave; MockMvc gives no hook to pause a transaction in the middle.
     */
    @Test
    void BR_AC_4_renamingWhileLoginsFail_losesNoFailure() throws Exception {
        MockHttpSession session = TestAccounts.register(mvc, EMAIL).session();

        Concurrently.run(
                () -> rename(session, "An 1"),
                () -> failLogin(),
                () -> rename(session, "An 2"),
                () -> failLogin(),
                () -> rename(session, "An 3"),
                () -> failLogin(),
                () -> rename(session, "An 4"),
                () -> failLogin());

        assertThat(failedCount()).isEqualTo(4);
    }

    /**
     * Two devices change the password from the same current one. The second waits for the row lock and
     * then sees the new password (400), or its session is already dropped by the new version (401).
     * Never two "successful" changes where the last one silently wins.
     */
    @Test
    void BR_AC_4_concurrentPasswordChanges_onlyOneSucceeds() throws Exception {
        Browser laptop = TestAccounts.register(mvc, EMAIL);
        Browser phone = TestAccounts.login(mvc, EMAIL, PASSWORD, false);

        List<Integer> statuses = Concurrently.run(
                () -> changePassword(laptop.session(), "mat-khau-moi-1"),
                () -> changePassword(phone.session(), "mat-khau-moi-2"));

        assertThat(statuses).containsOnlyOnce(204);
        assertThat(statuses).filteredOn(s -> s != 204).singleElement().isIn(400, 401);
        String winner = statuses.get(0) == 204 ? "mat-khau-moi-1" : "mat-khau-moi-2";
        assertThat(mvc.perform(loginRequest(EMAIL, winner, false))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .isEqualTo(201);
    }

    /**
     * A login with the old password racing a password change ends in only two ways: the login fails,
     * or it succeeds first and its session is dropped right after. Never a session on the old password.
     */
    @Test
    void BR_AC_4_loginWithOldPasswordRacingPasswordChange_neverKeepsASession() throws Exception {
        Browser owner = TestAccounts.register(mvc, EMAIL);

        List<MvcResult> results = Concurrently.run(
                () -> mvc.perform(loginRequest(EMAIL, PASSWORD, false)).andReturn(),
                () -> mvc.perform(put("/api/users/me/password")
                                .session(owner.session())
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json("currentPassword", PASSWORD, "newPassword", "mat-khau-moi-1")))
                        .andReturn());

        assertThat(results.get(1).getResponse().getStatus()).isEqualTo(204);
        MvcResult intruder = results.get(0);
        if (intruder.getResponse().getStatus() == 201) {
            MockHttpSession session = (MockHttpSession) intruder.getRequest().getSession(false);
            assertThat(mvc.perform(get("/api/users/me").session(session))
                            .andReturn()
                            .getResponse()
                            .getStatus())
                    .isEqualTo(401);
        } else {
            assertThat(intruder.getResponse().getStatus()).isEqualTo(401);
        }
    }

    /**
     * The review finding: login (password check, then token issue) racing a password change. Whatever
     * the interleaving, the intruder must end with neither a valid session nor a valid remember-me
     * cookie. Repeated over several rounds so different interleavings actually occur.
     */
    @Test
    void BR_AC_4_rememberMeLoginRacingPasswordChange_keepsNoAccess() throws Exception {
        Browser owner = TestAccounts.register(mvc, EMAIL);
        String current = PASSWORD;
        for (int round = 1; round <= 5; round++) {
            String next = "mat-khau-moi-" + round;
            String old = current;
            List<MvcResult> results = Concurrently.run(
                    () -> mvc.perform(loginRequest(EMAIL, old, true)).andReturn(),
                    () -> mvc.perform(owner.apply(put("/api/users/me/password"))
                                    .with(csrf())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(json("currentPassword", old, "newPassword", next)))
                            .andReturn());
            assertThat(results.get(1).getResponse().getStatus())
                    .as("round %d", round)
                    .isEqualTo(204);
            current = next;

            MvcResult intruder = results.get(0);
            if (intruder.getResponse().getStatus() == 201) {
                MockHttpSession session =
                        (MockHttpSession) intruder.getRequest().getSession(false);
                assertThat(status(get("/api/users/me").session(session)))
                        .as("session, round %d", round)
                        .isEqualTo(401);
                Cookie cookie = intruder.getResponse().getCookie(TestAccounts.REMEMBER_COOKIE);
                if (cookie != null && cookie.getMaxAge() > 0) {
                    assertThat(status(get("/api/users/me").cookie(cookie)))
                            .as("cookie, round %d", round)
                            .isEqualTo(401);
                }
            }
        }
    }

    /** Two tabs restore the login with the same token at once: both get in, one token remains current. */
    @Test
    void BR_AC_6_concurrentUseOfTheSameToken_bothSignIn() throws Exception {
        Cookie cookie = TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true).rememberCookie();

        List<Integer> statuses = Concurrently.repeat(
                2,
                () -> mvc.perform(get("/api/users/me").cookie(cookie))
                        .andReturn()
                        .getResponse()
                        .getStatus());

        assertThat(statuses).containsOnly(200);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM remember_me_token", Integer.class))
                .isEqualTo(1);
    }

    private int rename(MockHttpSession session, String name) throws Exception {
        return mvc.perform(patch("/api/users/me")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("displayName", name)))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private int failLogin() throws Exception {
        return mvc.perform(loginRequest(EMAIL, WRONG, false))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private int changePassword(MockHttpSession session, String newPassword) throws Exception {
        return mvc.perform(put("/api/users/me/password")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("currentPassword", PASSWORD, "newPassword", newPassword)))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private int status(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    private int failedCount() {
        return jdbc.queryForObject("SELECT failed_login_count FROM users", Integer.class);
    }
}
