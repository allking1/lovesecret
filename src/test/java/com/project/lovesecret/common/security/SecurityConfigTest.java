package com.project.lovesecret.common.security;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.lovesecret.support.IntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** SPEC §2 / §7.1: who may call what, CSRF, and the session/cookie settings. */
@IntegrationTest
class SecurityConfigTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    Environment environment;

    @Test
    void apiWithoutLogin_returns401Json() throws Exception {
        mvc.perform(get("/api/test/business-error"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void anonymousApiCall_doesNotCreateASession() throws Exception {
        MvcResult result = mvc.perform(get("/api/anything"))
                .andExpect(status().isUnauthorized())
                .andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    void writeWithoutCsrfToken_returns403Json() throws Exception {
        mvc.perform(post("/api/test/validate")
                        .with(user("an"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"An\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    /** Loading a page is enough to receive the CSRF cookie; no dedicated endpoint is needed. */
    @Test
    void pageLoad_setsCsrfCookieReadableByJs() throws Exception {
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(cookie().exists(SecurityConfig.CSRF_COOKIE))
                .andExpect(cookie().httpOnly(SecurityConfig.CSRF_COOKIE, false)); // JS must read it
    }

    /**
     * The browser flow end to end, as api.js does it: a write without a token is rejected but the
     * 403 carries a fresh cookie; sending that cookie's value back in the header is accepted.
     */
    @Test
    void rejectedWrite_carriesFreshCookie_whichIsThenAcceptedInHeader() throws Exception {
        Cookie csrfCookie = mvc.perform(post("/api/test/validate")
                        .with(user("an"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"An\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"))
                .andReturn()
                .getResponse()
                .getCookie(SecurityConfig.CSRF_COOKIE);
        assertThat(csrfCookie).isNotNull();

        mvc.perform(post("/api/test/validate")
                        .with(user("an"))
                        .cookie(csrfCookie)
                        .header(SecurityConfig.CSRF_HEADER, csrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"An\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("An"));
    }

    @Test
    void headerNotMatchingCookie_isRejected() throws Exception {
        mvc.perform(post("/api/test/validate")
                        .with(user("an"))
                        .cookie(new Cookie(SecurityConfig.CSRF_COOKIE, "token-a"))
                        .header(SecurityConfig.CSRF_HEADER, "token-b")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"An\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    @Test
    void formerCsrfEndpoint_isNowJustAProtectedApiPath() throws Exception {
        mvc.perform(get("/api/csrf")).andExpect(status().isUnauthorized());
    }

    @Test
    void realCsrfHelper_replacesAnExistingCsrfCookie() throws Exception {
        mvc.perform(post("/api/test/validate")
                        .with(user("an"))
                        .cookie(new Cookie(SecurityConfig.CSRF_COOKIE, "stale-token"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"An\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void staticFrontend_isPublic() throws Exception {
        mvc.perform(get("/index.html")).andExpect(status().isOk());
        mvc.perform(get("/styleguide.html")).andExpect(status().isOk());
        mvc.perform(get("/auth/login.html")).andExpect(status().isOk());
        mvc.perform(get("/auth/register.html")).andExpect(status().isOk());
        mvc.perform(get("/auth/account.html")).andExpect(status().isOk());
        mvc.perform(get("/auth/login.js")).andExpect(status().isOk());
        mvc.perform(get("/js/api.js")).andExpect(status().isOk());
        mvc.perform(get("/js/session.js")).andExpect(status().isOk());
        mvc.perform(get("/js/pages/home.js")).andExpect(status().isOk());
        mvc.perform(get("/pairing/pair.html")).andExpect(status().isOk());
        mvc.perform(get("/pairing/pair.js")).andExpect(status().isOk());
        mvc.perform(get("/js/pair-code-input.js")).andExpect(status().isOk());
        mvc.perform(get("/js/refresh.js")).andExpect(status().isOk());
        mvc.perform(get("/js/invite-card.js")).andExpect(status().isOk());
        mvc.perform(get("/js/postscript.js")).andExpect(status().isOk());
        mvc.perform(get("/js/shell.js")).andExpect(status().isOk());
        mvc.perform(get("/css/tokens.css")).andExpect(status().isOk());
        mvc.perform(get("/css/components.css")).andExpect(status().isOk());
        mvc.perform(get("/fonts/lora-latin.woff2")).andExpect(status().isOk());
        mvc.perform(get("/img/icons.svg")).andExpect(status().isOk());
    }

    /** Deny by default: a path that is neither static nor /api is refused, even when logged in. */
    @Test
    void unknownNonApiPath_isDenied() throws Exception {
        mvc.perform(get("/admin/export"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/admin/export").with(user("an")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    /** Module pages are opened one folder deep only, and never for /api paths. */
    @Test
    void staticPagePatterns_doNotReachDeeperPathsOrTheApi() throws Exception {
        mvc.perform(get("/a/b/c.html"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/a/b/c.js"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/users.js"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/users.html"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    /** Defence in depth against XSS: only scripts served by this app may run (rules/frontend.md). */
    @Test
    void securityHeaders_arePresentOnPages() throws Exception {
        mvc.perform(get("/index.html"))
                .andExpect(header().string("Content-Security-Policy", SecurityConfig.CONTENT_SECURITY_POLICY))
                .andExpect(header().string("Referrer-Policy", "same-origin"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"));
    }

    @Test
    void contentSecurityPolicy_forbidsInlineScripts() {
        assertThat(SecurityConfig.CONTENT_SECURITY_POLICY.split(";\\s*"))
                .contains("script-src 'self'")
                .noneMatch(directive -> directive.startsWith("script-src") && directive.contains("unsafe"));
    }

    @Test
    void sessionCookieAndEntityValidationSettings() {
        assertThat(environment.getProperty("server.servlet.session.cookie.name"))
                .isEqualTo("LOVESECRET_SESSION");
        assertThat(environment.getProperty("server.servlet.session.cookie.http-only"))
                .isEqualTo("true");
        assertThat(environment.getProperty("server.servlet.session.timeout")).isEqualTo("30m"); // BR-AC-6
        assertThat(environment.getProperty("spring.jpa.properties.jakarta.persistence.validation.mode"))
                .isEqualTo("none");
    }
}
