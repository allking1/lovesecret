package com.project.lovesecret.support;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.project.lovesecret.support.TestAccounts.Browser;
import java.time.Instant;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The diary API (SPEC 5.3) as one browser calls it, plus direct inserts of pages written at any time. */
public final class TestDiary {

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

    /** A page written at {@code createdAt}, inserted directly (no API, no couple check). */
    public static long insertEntry(JdbcTemplate jdbc, long coupleId, long authorId, String content, Instant createdAt) {
        jdbc.update(
                "INSERT INTO diary_entry (couple_id, author_id, content, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
                coupleId,
                authorId,
                content,
                TestPairing.utc(createdAt),
                TestPairing.utc(createdAt));
        return jdbc.queryForObject("SELECT MAX(id) FROM diary_entry", Long.class);
    }

    public static String contentOf(JdbcTemplate jdbc, long entryId) {
        return jdbc.queryForObject("SELECT content FROM diary_entry WHERE id = ?", String.class, entryId);
    }

    public static int entryCount(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM diary_entry", Integer.class);
    }
}
