package com.project.lovesecret.support;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.project.lovesecret.support.TestAccounts.Browser;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The diary API (SPEC 5.3) as one browser calls it, plus direct inserts of pages written at any time. */
public final class TestDiary {

    /** {@code diary.edit-window} of application.yml, for pages inserted without the API. */
    public static final Duration EDIT_WINDOW = Duration.ofMinutes(5);

    private TestDiary() {}

    public static ResultActions write(MockMvc mvc, Browser browser, String content) throws Exception {
        return mvc.perform(browser.apply(post("/api/diary-entries"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("content", content)));
    }

    /** Writes a page and returns its id; fails the test if writing fails. */
    public static long writeId(MockMvc mvc, Browser browser, String content) throws Exception {
        MvcResult result = write(mvc, browser, content).andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException(
                    "write failed: " + result.getResponse().getContentAsString());
        }
        return TestPairing.id(result);
    }

    public static ResultActions timeline(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(get("/api/diary-entries")));
    }

    public static ResultActions timeline(MockMvc mvc, Browser browser, String cursor) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/diary-entries").param("cursor", cursor);
        return mvc.perform(browser.apply(request));
    }

    public static ResultActions drafts(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(get("/api/diary-entries/drafts")));
    }

    public static ResultActions drafts(MockMvc mvc, Browser browser, String cursor) throws Exception {
        return mvc.perform(browser.apply(get("/api/diary-entries/drafts").param("cursor", cursor)));
    }

    public static ResultActions entry(MockMvc mvc, Browser browser, long entryId) throws Exception {
        return mvc.perform(browser.apply(get("/api/diary-entries/" + entryId)));
    }

    public static ResultActions edit(MockMvc mvc, Browser browser, long entryId, String content) throws Exception {
        return mvc.perform(browser.apply(patch("/api/diary-entries/" + entryId))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("content", content)));
    }

    public static ResultActions withdraw(MockMvc mvc, Browser browser, long entryId) throws Exception {
        return mvc.perform(
                browser.apply(delete("/api/diary-entries/" + entryId)).with(csrf()));
    }

    /** "Lưu nháp" from the composer: a new DRAFT page (BR-DI-8). */
    public static ResultActions saveDraft(MockMvc mvc, Browser browser, String content) throws Exception {
        return mvc.perform(browser.apply(post("/api/diary-entries/drafts"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("content", content)));
    }

    /** "Đăng ngay" (BR-DI-7). */
    public static ResultActions publish(MockMvc mvc, Browser browser, long entryId) throws Exception {
        return mvc.perform(browser.apply(post("/api/diary-entries/" + entryId + "/publish"))
                .with(csrf()));
    }

    /** "Viết lại" (BR-DI-8). */
    public static ResultActions redraft(MockMvc mvc, Browser browser, long entryId) throws Exception {
        return mvc.perform(browser.apply(post("/api/diary-entries/" + entryId + "/redraft"))
                .with(csrf()));
    }

    /** "Đăng" a page being rewritten (BR-DI-8). */
    public static ResultActions submit(MockMvc mvc, Browser browser, long entryId, String content) throws Exception {
        return mvc.perform(browser.apply(post("/api/diary-entries/" + entryId + "/submit"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("content", content)));
    }

    /**
     * A page written at {@code writtenAt} with the usual 5 minutes, inserted directly (no API, no couple check).
     */
    public static long insertEntry(JdbcTemplate jdbc, long coupleId, long authorId, String content, Instant writtenAt) {
        jdbc.update(
                "INSERT INTO diary_entry (couple_id, author_id, content, written_at, publish_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?)",
                coupleId,
                authorId,
                content,
                TestPairing.utc(writtenAt),
                TestPairing.utc(writtenAt.plus(EDIT_WINDOW)),
                TestPairing.utc(writtenAt));
        return jdbc.queryForObject("SELECT MAX(id) FROM diary_entry", Long.class);
    }

    /** A DRAFT page (BR-DI-8) last written at {@code writtenAt}, inserted directly. */
    public static long insertDraft(JdbcTemplate jdbc, long coupleId, long authorId, String content, Instant writtenAt) {
        jdbc.update(
                "INSERT INTO diary_entry (couple_id, author_id, content, written_at, publish_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, NULL, ?)",
                coupleId,
                authorId,
                content,
                TestPairing.utc(writtenAt),
                TestPairing.utc(writtenAt));
        return jdbc.queryForObject("SELECT MAX(id) FROM diary_entry", Long.class);
    }

    /** {@code publish_at} as stored, or {@code null} for a DRAFT page. */
    public static Instant publishAtOf(JdbcTemplate jdbc, long entryId) {
        LocalDateTime value =
                jdbc.queryForObject("SELECT publish_at FROM diary_entry WHERE id = ?", LocalDateTime.class, entryId);
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }

    public static String contentOf(JdbcTemplate jdbc, long entryId) {
        return jdbc.queryForObject("SELECT content FROM diary_entry WHERE id = ?", String.class, entryId);
    }

    public static int entryCount(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM diary_entry", Integer.class);
    }
}
