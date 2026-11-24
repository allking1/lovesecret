package com.project.lovesecret.support;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * Registers and signs in through the real API, the way the browser does, and hands back what a
 * browser would keep: the session and the remember-me cookie.
 */
public final class TestAccounts {

    public static final String PASSWORD = "mat-khau-an-toan";
    public static final String REMEMBER_COOKIE = "LOVESECRET_REMEMBER";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private TestAccounts() {}

    /** What the browser holds after signing in. {@code rememberCookie} is null without "remember me". */
    public record Browser(MockHttpSession session, Cookie rememberCookie, MvcResult result) {

        /** Same browser on its next request: session + remember-me cookie. */
        public MockHttpServletRequestBuilder apply(MockHttpServletRequestBuilder request) {
            if (session != null) {
                request.with(BrowserSession.of(session));
            }
            if (rememberCookie != null) {
                request.cookie(rememberCookie);
            }
            return request;
        }
    }

    public static Browser register(MockMvc mvc, String email) throws Exception {
        return register(mvc, email, PASSWORD, "An", false);
    }

    public static Browser register(MockMvc mvc, String email, String password, String displayName, boolean remember)
            throws Exception {
        MvcResult result = mvc.perform(post("/api/users")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(
                                "email",
                                email,
                                "password",
                                password,
                                "displayName",
                                displayName,
                                "rememberMe",
                                remember)))
                .andReturn();
        return browser(result);
    }

    public static Browser login(MockMvc mvc, String email, String password, boolean remember) throws Exception {
        MvcResult result = mvc.perform(loginRequest(email, password, remember)).andReturn();
        return browser(result);
    }

    public static MockHttpServletRequestBuilder loginRequest(String email, String password, boolean remember) {
        return post("/api/sessions")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("email", email, "password", password, "rememberMe", remember));
    }

    /** JSON object from alternating keys and values, e.g. {@code json("email", "a@b.vn", "rememberMe", true)}. */
    public static String json(Object... keysAndValues) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            body.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return JSON.writeValueAsString(body);
    }

    private static Browser browser(MvcResult result) {
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        Cookie remember = result.getResponse().getCookie(REMEMBER_COOKIE);
        if (remember != null && remember.getMaxAge() == 0) {
            remember = null;
        }
        return new Browser(session, remember, result);
    }
}
