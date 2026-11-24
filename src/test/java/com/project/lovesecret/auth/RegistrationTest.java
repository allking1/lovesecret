package com.project.lovesecret.auth;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.PASSWORD;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.TestAccounts;
import com.project.lovesecret.support.TestAccounts.Browser;
import java.text.Normalizer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** SPEC 5.1 BR-AC-1…3: {@code POST /api/users}. */
@IntegrationTest
class RegistrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void BR_AC_1_registerCreatesTheAccountAndSignsIn() throws Exception {
        Browser browser = TestAccounts.register(mvc, "an@mail.com", PASSWORD, "An", false);

        assertThat(browser.result().getResponse().getStatus()).isEqualTo(201);
        assertThat(browser.result().getResponse().getHeader("Location")).isEqualTo("/api/users/me");
        mvc.perform(get("/api/users/me").session(browser.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("an@mail.com"))
                .andExpect(jsonPath("$.displayName").value("An"))
                .andExpect(jsonPath("$.id").doesNotExist());
    }

    @Test
    void BR_AC_1_passwordIsStoredAsBcryptHashOnly() throws Exception {
        TestAccounts.register(mvc, "an@mail.com");

        String hash = jdbc.queryForObject("SELECT password_hash FROM users", String.class);
        assertThat(hash).startsWith("{bcrypt}$2").doesNotContain(PASSWORD);
    }

    @Test
    void BR_AC_1_duplicateEmail_409OnEmailField_ignoringCaseAndSpaces() throws Exception {
        TestAccounts.register(mvc, "an@mail.com");

        register("  AN@Mail.com ", PASSWORD, "An khác")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"))
                .andExpect(jsonPath("$.fields.email").value("Email này đã được dùng cho một tài khoản khác."));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void BR_AC_2_registerStoresAUniquePairCode() throws Exception {
        TestAccounts.register(mvc, "an@mail.com");
        TestAccounts.register(mvc, "binh@mail.com");

        var codes = jdbc.queryForList("SELECT pair_code FROM users", String.class);
        assertThat(codes)
                .hasSize(2)
                .doesNotHaveDuplicates()
                .allMatch(c -> c.matches("[2-9ABCDEFGHJKMNPQRSTUVWXYZ]{8}"));
    }

    @Test
    void BR_AC_3_emailIsStoredTrimmedAndLowerCased() throws Exception {
        register("  An.Nguyen@Mail.COM ", PASSWORD, "An").andExpect(status().isCreated());

        assertThat(jdbc.queryForObject("SELECT email FROM users", String.class)).isEqualTo("an.nguyen@mail.com");
    }

    @Test
    void BR_AC_3_invalidInput_reportsEachField() throws Exception {
        register("not-an-email", "short", "   ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.email").value("Email không đúng định dạng."))
                .andExpect(jsonPath("$.fields.password").value("Mật khẩu cần từ 8 đến 64 ký tự."))
                .andExpect(jsonPath("$.fields.displayName").value("Không được để trống."));
    }

    @Test
    void BR_AC_3_displayNameOver50Characters_isRejected() throws Exception {
        register("an@mail.com", PASSWORD, "a".repeat(51))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.displayName").value("Tối đa 50 ký tự."));
    }

    @Test
    void BR_AC_3_passwordOver72Bytes_isRejected() throws Exception {
        register("an@mail.com", "ệ".repeat(30), "An")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.password").exists());
    }

    @Test
    void BR_AC_3_displayNameIsStoredNormalized() throws Exception {
        String nfd = Normalizer.normalize("  Ánh  ", Normalizer.Form.NFD);
        register("anh@mail.com", PASSWORD, nfd).andExpect(status().isCreated());

        assertThat(jdbc.queryForObject("SELECT display_name FROM users", String.class))
                .isEqualTo("Ánh");
    }

    /** Spaces are part of the password; accents typed decomposed still match (NFC). */
    @Test
    void BR_AC_3_passwordIsNotTrimmed_butNfcNormalized() throws Exception {
        String password = "  mật khẩu  ";
        register("an@mail.com", password, "An").andExpect(status().isCreated());

        mvc.perform(TestAccounts.loginRequest("an@mail.com", password.strip(), false))
                .andExpect(status().isUnauthorized());
        mvc.perform(TestAccounts.loginRequest(
                        "an@mail.com", Normalizer.normalize(password, Normalizer.Form.NFD), false))
                .andExpect(status().isCreated());
    }

    @Test
    void BR_AC_1_registrationIsPublic_butNeedsCsrf() throws Exception {
        mvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("email", "an@mail.com", "password", PASSWORD, "displayName", "An")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    @Test
    void BR_AC_1_responseExposesNothingInternal() throws Exception {
        register("an@mail.com", PASSWORD, "An")
                .andExpect(header().doesNotExist("X-Powered-By"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.pairCode").doesNotExist());
    }

    private ResultActions register(String email, String password, String displayName) throws Exception {
        return mvc.perform(post("/api/users")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("email", email, "password", password, "displayName", displayName, "rememberMe", false)));
    }
}
