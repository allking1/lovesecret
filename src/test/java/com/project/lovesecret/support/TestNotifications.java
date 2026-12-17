package com.project.lovesecret.support;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.project.lovesecret.support.TestAccounts.Browser;
import java.time.Instant;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Notifications (SPEC 5.8) through the real API, plus direct reads and inserts for assertions and setups. */
public final class TestNotifications {

    private TestNotifications() {}

    public static ResultActions list(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(get("/api/notifications")));
    }

    public static ResultActions list(MockMvc mvc, Browser browser, String cursor) throws Exception {
        return mvc.perform(browser.apply(get("/api/notifications").param("cursor", cursor)));
    }

    public static ResultActions unreadCount(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(get("/api/notifications/unread-count")));
    }

    public static ResultActions markRead(MockMvc mvc, Browser browser, long id) throws Exception {
        return mvc.perform(
                browser.apply(post("/api/notifications/" + id + "/read")).with(csrf()));
    }

    public static ResultActions readAll(MockMvc mvc, Browser browser, String body) throws Exception {
        return mvc.perform(browser.apply(post("/api/notifications/read-all"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    /** A notification inserted directly (any time, any kind); returns its id. */
    public static long insert(JdbcTemplate jdbc, long userId, String type, String content, Instant createdAt) {
        jdbc.update(
                "INSERT INTO notification (user_id, type, content, created_at) VALUES (?, ?, ?, ?)",
                userId,
                type,
                content,
                TestPairing.utc(createdAt));
        return jdbc.queryForObject("SELECT MAX(id) FROM notification", Long.class);
    }

    /** The kinds of {@code userId}'s notifications, oldest first. */
    public static List<String> typesOf(JdbcTemplate jdbc, long userId) {
        return jdbc.queryForList("SELECT type FROM notification WHERE user_id = ? ORDER BY id", String.class, userId);
    }

    /** The sentences of {@code userId}'s notifications, oldest first. */
    public static List<String> contentsOf(JdbcTemplate jdbc, long userId) {
        return jdbc.queryForList(
                "SELECT content FROM notification WHERE user_id = ? ORDER BY id", String.class, userId);
    }

    /** {@code read_at} as stored ({@code null} = unread). */
    public static Object readAtOf(JdbcTemplate jdbc, long id) {
        return jdbc.queryForObject("SELECT read_at FROM notification WHERE id = ?", Object.class, id);
    }
}
