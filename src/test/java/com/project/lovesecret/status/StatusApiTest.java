package com.project.lovesecret.status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.support.IntegrationTest;
import com.project.lovesecret.support.MutableClock;
import com.project.lovesecret.support.TestAccounts;
import com.project.lovesecret.support.TestAccounts.Browser;
import com.project.lovesecret.support.TestPairing;
import com.project.lovesecret.support.TestPairing.Pair;
import com.project.lovesecret.support.TestStatus;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** SPEC 5.4 Status (BR-ST-1…3) and the couple rules every couple feature follows (SPEC 5, BR-BR-2). */
@IntegrationTest
class StatusApiTest {

    private static final Duration TTL = Duration.ofHours(24);
    private static final Duration MICRO = Duration.ofNanos(1_000);

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    StatusProperties properties;

    Pair pair;
    long an;

    @BeforeEach
    void pairUp() throws Exception {
        pair = TestPairing.pair(mvc, "an@mail.com", "binh@mail.com");
        an = TestPairing.userId(jdbc, "an@mail.com");
    }

    // --- BR-ST-1: free text, at most 60 characters ---

    @Test
    void BR_ST_1_sixtyCharsAccepted_sixtyOneRejected() throws Exception {
        TestStatus.set(mvc, pair.a(), "a".repeat(60))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("a".repeat(60)));

        TestStatus.set(mvc, pair.a(), "b".repeat(61))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.content").value("Tối đa 60 ký tự."));
        assertThat(storedContent(an)).isEqualTo("a".repeat(60));
    }

    @Test
    void BR_ST_1_countsNfcCodePoints() throws Exception {
        // "ế" typed as e + two combining marks is 3 code points, 1 character after NFC.
        String decomposed = Normalizer.normalize("ế".repeat(60), Normalizer.Form.NFD);

        TestStatus.set(mvc, pair.a(), decomposed)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("ế".repeat(60)));
        TestStatus.set(mvc, pair.a(), "😀".repeat(60)).andExpect(status().isOk());
        TestStatus.set(mvc, pair.a(), "😀".repeat(61)).andExpect(status().isBadRequest());
        assertThat(storedContent(an)).isEqualTo("😀".repeat(60));
    }

    @Test
    void BR_ST_1_blankRejected() throws Exception {
        TestStatus.set(mvc, pair.a(), "   \t ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fields.content").value("Không được để trống."));

        assertThat(rowCount()).isZero();
    }

    @Test
    void BR_ST_1_trimmedAndNormalizedBeforeSaving() throws Exception {
        TestStatus.set(mvc, pair.a(), "  Đang ở thư viện  ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Đang ở thư viện"));

        TestStatus.board(mvc, pair.b()).andExpect(jsonPath("$.partner.content").value("Đang ở thư viện"));
        assertThat(storedContent(an)).isEqualTo("Đang ở thư viện");
    }

    // --- BR-ST-2: shown to the partner, expires 24h after it was set ---

    @Test
    void BR_ST_2_partnerSeesMyStatus() throws Exception {
        String setAt = JsonPath.read(
                TestStatus.set(mvc, pair.a(), "Nhớ em")
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.setAt");

        String partnerView = TestStatus.board(mvc, pair.b())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mine").doesNotExist())
                .andExpect(jsonPath("$.partner.content").value("Nhớ em"))
                .andExpect(jsonPath("$.partner.setAt").value(setAt))
                .andExpect(jsonPath("$.now").exists())
                .andReturn()
                .getResponse()
                .getContentAsString();
        TestStatus.board(mvc, pair.a()).andExpect(jsonPath("$.mine.content").value("Nhớ em"));

        // Only the text and its times: no ids, no e-mail.
        Map<String, Object> partner = JsonPath.read(partnerView, "$.partner");
        assertThat(partner).containsOnlyKeys("content", "setAt", "expiresAt");
        assertThat(partnerView).doesNotContain("@mail.com");
        // The native upsert stores the instant as UTC, like every DATETIME(6) column.
        assertThat(jdbc.queryForObject("SELECT set_at FROM status WHERE user_id = ?", LocalDateTime.class, an))
                .isEqualTo(TestPairing.utc(Instant.parse(setAt)));
    }

    @Test
    void BR_ST_2_clearRemovesRowLeftFromOldCouple() throws Exception {
        Pair other = TestPairing.pair(mvc, "chi@mail.com", "dung@mail.com");
        jdbc.update(
                "INSERT INTO status (user_id, couple_id, content, set_at) VALUES (?, ?, 'Cũ', ?)",
                an,
                other.coupleId(),
                TestPairing.utc(clock.instant()));

        TestStatus.clear(mvc, pair.a()).andExpect(status().isNoContent());

        assertThat(rowCount()).isZero();
    }

    @Test
    void BR_ST_2_expiresExactlyAfter24h_forBoth() throws Exception {
        TestStatus.set(mvc, pair.a(), "Đi học nhé").andExpect(status().isOk());

        clock.advance(TTL.minus(MICRO));
        TestStatus.board(mvc, pair.b()).andExpect(jsonPath("$.partner.content").value("Đi học nhé"));
        TestStatus.board(mvc, pair.a()).andExpect(jsonPath("$.mine.content").value("Đi học nhé"));

        clock.advance(MICRO);
        TestStatus.board(mvc, pair.b()).andExpect(jsonPath("$.partner").doesNotExist());
        TestStatus.board(mvc, pair.a()).andExpect(jsonPath("$.mine").doesNotExist());

        clock.advance(MICRO);
        TestStatus.board(mvc, pair.b()).andExpect(jsonPath("$.partner").doesNotExist());
    }

    @Test
    void BR_ST_2_expiresAtIsSetAtPlusTtl() throws Exception {
        String body =
                TestStatus.set(mvc, pair.a(), "Một").andReturn().getResponse().getContentAsString();

        String setAt = JsonPath.read(body, "$.setAt");
        String expiresAt = JsonPath.read(body, "$.expiresAt");
        assertThat(Instant.parse(expiresAt)).isEqualTo(Instant.parse(setAt).plus(TTL));
    }

    @Test
    void BR_ST_2_newStatusReplacesOld_andRestartsTtl() throws Exception {
        TestStatus.set(mvc, pair.a(), "Một").andExpect(status().isOk());
        clock.advance(Duration.ofHours(20));
        TestStatus.set(mvc, pair.a(), "Một").andExpect(status().isOk()); // same text still restarts the 24h

        clock.advance(Duration.ofHours(5)); // 25h after the first one
        TestStatus.board(mvc, pair.b()).andExpect(jsonPath("$.partner.content").value("Một"));

        TestStatus.set(mvc, pair.a(), "Hai").andExpect(status().isOk());
        TestStatus.board(mvc, pair.b()).andExpect(jsonPath("$.partner.content").value("Hai"));
    }

    @Test
    void BR_ST_2_ownerCanClear_partnerSeesNone() throws Exception {
        TestStatus.set(mvc, pair.a(), "Một").andExpect(status().isOk());

        TestStatus.clear(mvc, pair.a()).andExpect(status().isNoContent());

        TestStatus.board(mvc, pair.b()).andExpect(jsonPath("$.partner").doesNotExist());
        assertThat(rowCount()).isZero();
    }

    @Test
    void BR_ST_2_clearIsIdempotent_204() throws Exception {
        TestStatus.clear(mvc, pair.a()).andExpect(status().isNoContent());

        TestStatus.set(mvc, pair.a(), "Một").andExpect(status().isOk());
        clock.advance(TTL.plusHours(1));
        TestStatus.clear(mvc, pair.a()).andExpect(status().isNoContent());
        TestStatus.clear(mvc, pair.a()).andExpect(status().isNoContent());
    }

    @Test
    void BR_ST_2_partnerCannotClearMyStatus() throws Exception {
        TestStatus.set(mvc, pair.a(), "Của An").andExpect(status().isOk());

        TestStatus.clear(mvc, pair.b()).andExpect(status().isNoContent()); // clears only Bình's own

        TestStatus.board(mvc, pair.b()).andExpect(jsonPath("$.partner.content").value("Của An"));
    }

    // --- BR-ST-3: no history ---

    @Test
    void BR_ST_3_onlyOneRowPerUser() throws Exception {
        for (int i = 1; i <= 5; i++) {
            TestStatus.set(mvc, pair.a(), "Lần " + i).andExpect(status().isOk());
            clock.advance(Duration.ofMinutes(1));
        }

        assertThat(rowCount()).isEqualTo(1);
        assertThat(storedContent(an)).isEqualTo("Lần 5");
    }

    // --- Who may read and write (SPEC 5, §7.1) ---

    @Test
    void notPaired_allEndpoints_403NotInCouple() throws Exception {
        Browser single = TestPairing.register(mvc, "mot@mail.com", "Một mình");

        TestStatus.board(mvc, single)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
        TestStatus.set(mvc, single, "Chào")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
        TestStatus.clear(mvc, single)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_IN_COUPLE"));
        assertThat(rowCount()).isZero();
    }

    @Test
    void unauthenticated_401() throws Exception {
        mvc.perform(get("/api/statuses"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void missingCsrf_403() throws Exception {
        mvc.perform(pair.a()
                        .apply(put("/api/statuses/me"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(TestAccounts.json("content", "Chào")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        assertThat(rowCount()).isZero();
    }

    @Test
    void otherCoupleCannotSeeStatus() throws Exception {
        TestStatus.set(mvc, pair.a(), "Chỉ cho Bình").andExpect(status().isOk());
        Pair other = TestPairing.pair(mvc, "chi@mail.com", "dung@mail.com");

        TestStatus.board(mvc, other.a())
                .andExpect(jsonPath("$.mine").doesNotExist())
                .andExpect(jsonPath("$.partner").doesNotExist());
    }

    /** A row left behind by an older couple (slice 10 deletes them on ENDED) must never show. */
    @Test
    void staleRowFromOldCouple_notShown() throws Exception {
        Pair other = TestPairing.pair(mvc, "chi@mail.com", "dung@mail.com");
        jdbc.update(
                "INSERT INTO status (user_id, couple_id, content, set_at) VALUES (?, ?, 'Cũ', ?)",
                an,
                other.coupleId(),
                TestPairing.utc(clock.instant()));

        TestStatus.board(mvc, pair.b()).andExpect(jsonPath("$.partner").doesNotExist());
        TestStatus.board(mvc, pair.a()).andExpect(jsonPath("$.mine").doesNotExist());
        TestStatus.board(mvc, other.a()).andExpect(jsonPath("$.partner").doesNotExist());
    }

    // --- BR-BR-2: PAUSED reads, does not write ---

    @Test
    void BR_BR_2_paused_readAllowed_setAndClear409CouplePaused() throws Exception {
        TestStatus.set(mvc, pair.a(), "Trước khi tạm ngưng").andExpect(status().isOk());
        TestPairing.pause(jdbc, pair.coupleId(), an, clock.instant());

        TestStatus.board(mvc, pair.b())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.partner.content").value("Trước khi tạm ngưng"));
        TestStatus.set(mvc, pair.a(), "Sau")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));
        TestStatus.clear(mvc, pair.a())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPLE_PAUSED"));
        assertThat(storedContent(an)).isEqualTo("Trước khi tạm ngưng");
    }

    // --- Schema and configuration agree ---

    /** VARCHAR counts characters (code points); raising status.max-length needs a new migration. */
    @Test
    void statusColumnFitsMaxLength() {
        Integer column = jdbc.queryForObject(
                "SELECT character_maximum_length FROM information_schema.columns "
                        + "WHERE table_schema = DATABASE() AND table_name = 'status' AND column_name = 'content'",
                Integer.class);

        assertThat(column).isGreaterThanOrEqualTo(properties.maxLength());
    }

    private String storedContent(long userId) {
        return jdbc.queryForObject("SELECT content FROM status WHERE user_id = ?", String.class, userId);
    }

    private int rowCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM status", Integer.class);
    }
}
