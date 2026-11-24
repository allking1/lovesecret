package com.project.lovesecret.auth;

import static com.project.lovesecret.support.TestAccounts.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.lovesecret.common.security.SecurityConfig;
import com.project.lovesecret.support.BrowserSession;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.TestAccounts;
import jakarta.servlet.http.Cookie;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Session handling around login (memory note "slice 2 auth security"): fixation, CSRF rotation, access. */
@IntegrationTest
class AuthSecurityTest {

    private static final String EMAIL = "an@mail.com";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    /** A session id known before login (e.g. planted by an attacker) must not survive it. */
    @Test
    void login_changesTheSessionId() throws Exception {
        TestAccounts.register(mvc, EMAIL);
        MockHttpSession session = new MockHttpSession();
        String before = session.getId();

        mvc.perform(TestAccounts.loginRequest(EMAIL, PASSWORD, false).with(BrowserSession.of(session)))
                .andExpect(status().isCreated());

        assertThat(session.getId()).isNotEqualTo(before);
        mvc.perform(get("/api/users/me").session(session)).andExpect(status().isOk());
    }

    @Test
    void login_rotatesTheCsrfToken() throws Exception {
        TestAccounts.register(mvc, EMAIL);

        MvcResult result = mvc.perform(TestAccounts.loginRequest(EMAIL, PASSWORD, false))
                .andExpect(status().isCreated())
                .andReturn();

        // The browser keeps the last Set-Cookie of a name: the old token is cleared, then a new one is set.
        String sent = result.getRequest().getHeader(SecurityConfig.CSRF_HEADER);
        List<Cookie> csrfCookies = Arrays.stream(result.getResponse().getCookies())
                .filter(c -> c.getName().equals(SecurityConfig.CSRF_COOKIE))
                .toList();
        assertThat(csrfCookies).isNotEmpty();
        assertThat(csrfCookies.getLast().getValue()).isNotEmpty().isNotEqualTo(sent);
    }

    @Test
    void onlyRegisterAndLoginArePublic() throws Exception {
        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/sessions")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/users/me/password")).andExpect(status().isForbidden()); // no CSRF, before auth
    }

    /** A session from before a password change is dropped on its next request (BR-AC-4). */
    @Test
    void staleCredentialsVersion_dropsTheSession() throws Exception {
        MockHttpSession session = TestAccounts.register(mvc, EMAIL).session();
        jdbc.update("UPDATE users SET credentials_version = credentials_version + 1");

        mvc.perform(get("/api/users/me").session(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void anonymousCalls_doNotCreateSessions() throws Exception {
        MvcResult result = mvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
    }
}
