package com.project.lovesecret.support;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.support.TestAccounts.Browser;
import java.time.Duration;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** Breakup and archive calls (SPEC 5.7) for integration tests. */
public final class TestBreakup {

    /** {@code breakup.pause-duration} in application.yml. */
    public static final Duration PAUSE = Duration.ofHours(72);

    private TestBreakup() {}

    public static ResultActions breakup(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(post("/api/couples/current/breakup")).with(csrf()));
    }

    public static ResultActions restore(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(post("/api/couples/current/restore")).with(csrf()));
    }

    public static ResultActions current(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(get("/api/couples/current")));
    }

    public static ResultActions archives(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(get("/api/archives")));
    }

    public static ResultActions archives(MockMvc mvc, Browser browser, String cursor) throws Exception {
        return mvc.perform(browser.apply(get("/api/archives").param("cursor", cursor)));
    }

    public static ResultActions archive(MockMvc mvc, Browser browser, long archiveId) throws Exception {
        return mvc.perform(browser.apply(get("/api/archives/" + archiveId)));
    }

    public static ResultActions items(MockMvc mvc, Browser browser, long archiveId, String type) throws Exception {
        return mvc.perform(
                browser.apply(get("/api/archives/" + archiveId + "/items").param("type", type)));
    }

    public static ResultActions items(MockMvc mvc, Browser browser, long archiveId, String type, String cursor)
            throws Exception {
        return mvc.perform(browser.apply(
                get("/api/archives/" + archiveId + "/items").param("type", type).param("cursor", cursor)));
    }

    /** The id of the caller's newest archive, as listed by the API. */
    public static long newestArchiveId(MockMvc mvc, Browser browser) throws Exception {
        MvcResult result = archives(mvc, browser).andReturn();
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.items[0].id");
        return id.longValue();
    }

    public static String coupleStatus(JdbcTemplate jdbc, long coupleId) {
        return jdbc.queryForObject("SELECT status FROM couple WHERE id = ?", String.class, coupleId);
    }

    public static int archiveCount(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM archive", Integer.class);
    }

    /** Archive items of one owner and couple as {@code TYPE/ORIGIN/STATE/content}, oldest written first. */
    public static List<String> itemsOf(JdbcTemplate jdbc, long coupleId, long ownerId) {
        return jdbc.queryForList("""
                SELECT CONCAT(i.item_type, '/', i.origin, '/', i.state, '/', i.content)
                FROM archive_item i JOIN archive a ON a.id = i.archive_id
                WHERE a.couple_id = ? AND a.owner_id = ?
                ORDER BY i.written_at, i.id""", String.class, coupleId, ownerId);
    }

    public static Long currentCoupleOf(JdbcTemplate jdbc, long userId) {
        return jdbc.queryForObject("SELECT current_couple_id FROM users WHERE id = ?", Long.class, userId);
    }
}
