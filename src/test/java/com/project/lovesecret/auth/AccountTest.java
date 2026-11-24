package com.project.lovesecret.auth;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.PASSWORD;
import static com.project.lovesecret.support.TestAccounts.json;
import static com.project.lovesecret.support.TestAccounts.loginRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.TestAccounts;
import com.project.lovesecret.support.TestAccounts.Browser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** SPEC BR-AC-4: logout, change display name, change password. */
@IntegrationTest
class AccountTest {

    private static final String EMAIL = "an@mail.com";
    private static final String NEW_PASSWORD = "mat-khau-moi-123";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private Browser browser;

    @BeforeEach
    void signedIn() throws Exception {
        browser = TestAccounts.register(mvc, EMAIL, PASSWORD, "An", true);
    }

    // ---------------------------------------------------------------- logout

    @Test
    void BR_AC_4_logoutEndsTheSessionAndForgetsTheBrowser() throws Exception {
        mvc.perform(browser.apply(delete("/api/sessions/current")).with(csrf()))
                .andExpect(status().isNoContent())
                .andExpect(cookie().maxAge(TestAccounts.REMEMBER_COOKIE, 0))
                .andExpect(cookie().maxAge("LOVESECRET_SESSION", 0));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM remember_me_token", Integer.class))
                .isZero();
        // Neither the old session nor the old remember-me cookie signs in any more.
        mvc.perform(browser.apply(get("/api/users/me"))).andExpect(status().isUnauthorized());
    }

    @Test
    void BR_AC_4_logoutRequiresCsrf() throws Exception {
        mvc.perform(browser.apply(delete("/api/sessions/current")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        mvc.perform(get("/api/users/me").session(browser.session())).andExpect(status().isOk());
    }

    @Test
    void BR_AC_4_logoutWithoutSession_isStill204() throws Exception {
        mvc.perform(delete("/api/sessions/current").with(csrf())).andExpect(status().isNoContent());
    }

    // ---------------------------------------------------------------- display name

    @Test
    void BR_AC_4_changeDisplayName() throws Exception {
        mvc.perform(patch("/api/users/me")
                        .session(browser.session())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("displayName", "  An yêu  ")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("An yêu"));

        mvc.perform(get("/api/users/me").session(browser.session()))
                .andExpect(jsonPath("$.displayName").value("An yêu"));
    }

    @Test
    void BR_AC_4_blankDisplayName_isRejected() throws Exception {
        mvc.perform(patch("/api/users/me")
                        .session(browser.session())
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("displayName", " ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.displayName").value("Không được để trống."));
    }

    @Test
    void BR_AC_4_accountEndpoints_needLogin() throws Exception {
        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/users/me")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- password

    @Test
    void BR_AC_4_changePassword_oldPasswordStopsWorking() throws Exception {
        changePassword(browser, PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());

        mvc.perform(loginRequest(EMAIL, PASSWORD, false)).andExpect(status().isUnauthorized());
        mvc.perform(loginRequest(EMAIL, NEW_PASSWORD, false)).andExpect(status().isCreated());
    }

    @Test
    void BR_AC_4_wrongCurrentPassword_400OnTheField() throws Exception {
        changePassword(browser, "khong-phai-mat-khau", NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INCORRECT"))
                .andExpect(jsonPath("$.fields.currentPassword").value("Mật khẩu hiện tại không đúng."));
    }

    @Test
    void BR_AC_4_wrongCurrentPassword_countsTowardTheLock() throws Exception {
        for (int i = 0; i < 4; i++) {
            changePassword(browser, "khong-phai-mat-khau", NEW_PASSWORD).andExpect(status().isBadRequest());
        }
        changePassword(browser, "khong-phai-mat-khau", NEW_PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("LOGIN_LOCKED"));

        mvc.perform(loginRequest(EMAIL, PASSWORD, false)).andExpect(status().isTooManyRequests());
        changePassword(browser, PASSWORD, NEW_PASSWORD).andExpect(status().isTooManyRequests());
    }

    @Test
    void BR_AC_4_newPasswordMustDifferFromCurrent() throws Exception {
        changePassword(browser, PASSWORD, PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.newPassword").value("Mật khẩu mới phải khác mật khẩu hiện tại."));
    }

    @Test
    void BR_AC_4_newPasswordIsValidated() throws Exception {
        changePassword(browser, PASSWORD, "ngan")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.newPassword").value("Mật khẩu cần từ 8 đến 64 ký tự."));
    }

    /** Other sessions and other "remember me" browsers end; the browser that changed it stays in. */
    @Test
    void BR_AC_4_changePassword_signsOutEverywhereElse_keepsThisBrowser() throws Exception {
        Browser phone = TestAccounts.login(mvc, EMAIL, PASSWORD, true);

        changePassword(browser, PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());

        mvc.perform(get("/api/users/me").session(phone.session())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users/me").cookie(phone.rememberCookie())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users/me").session(browser.session())).andExpect(status().isOk());
        mvc.perform(get("/api/users/me").cookie(browser.rememberCookie())).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM remember_me_token", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void BR_AC_4_changePassword_givesThisBrowserANewSessionId() throws Exception {
        String before = browser.session().getId();

        changePassword(browser, PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());

        assertThat(browser.session().getId()).isNotEqualTo(before);
    }

    private ResultActions changePassword(Browser who, String current, String next) throws Exception {
        return mvc.perform(who.apply(put("/api/users/me/password"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("currentPassword", current, "newPassword", next)));
    }
}
