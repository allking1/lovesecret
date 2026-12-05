package com.project.lovesecret.support;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.project.lovesecret.support.TestAccounts.Browser;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** The event API (SPEC 5.2) as one browser calls it, plus direct inserts and reads of the event tables. */
public final class TestEvents {

    private TestEvents() {}

    public static ResultActions create(MockMvc mvc, Browser browser, String name, String originDate, String countType)
            throws Exception {
        return createRaw(mvc, browser, json("name", name, "originDate", originDate, "countType", countType));
    }

    /** {@code POST /api/events} with any JSON body, e.g. a field left out. */
    public static ResultActions createRaw(MockMvc mvc, Browser browser, String body) throws Exception {
        return mvc.perform(browser.apply(post("/api/events"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    /** Creates an event and returns its id; fails the test if creating fails. */
    public static long createId(MockMvc mvc, Browser browser, String name, String originDate, String countType)
            throws Exception {
        MvcResult result = create(mvc, browser, name, originDate, countType).andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException(
                    "create failed: " + result.getResponse().getContentAsString());
        }
        return TestPairing.id(result);
    }

    public static ResultActions list(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(MockMvcRequestBuilders.get("/api/events")));
    }

    public static ResultActions list(MockMvc mvc, Browser browser, String cursor) throws Exception {
        return mvc.perform(
                browser.apply(MockMvcRequestBuilders.get("/api/events").param("cursor", cursor)));
    }

    public static ResultActions get(MockMvc mvc, Browser browser, long eventId) throws Exception {
        return mvc.perform(browser.apply(MockMvcRequestBuilders.get("/api/events/" + eventId)));
    }

    /** {@code PATCH /api/events/{id}} with a JSON body holding only the fields to change. */
    public static ResultActions update(MockMvc mvc, Browser browser, long eventId, String body) throws Exception {
        return mvc.perform(browser.apply(patch("/api/events/" + eventId))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    public static ResultActions delete(MockMvc mvc, Browser browser, long eventId) throws Exception {
        return mvc.perform(browser.apply(MockMvcRequestBuilders.delete("/api/events/" + eventId))
                .with(csrf()));
    }

    /** An event inserted directly (no API, no checks); returns its id. */
    public static long insertEvent(
            JdbcTemplate jdbc,
            long coupleId,
            long ownerId,
            String name,
            LocalDate originDate,
            String countType,
            Instant now) {
        jdbc.update(
                "INSERT INTO event (couple_id, owner_id, name, origin_date, count_type, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                coupleId,
                ownerId,
                name,
                originDate,
                countType,
                TestPairing.utc(now),
                TestPairing.utc(now));
        return jdbc.queryForObject("SELECT MAX(id) FROM event", Long.class);
    }

    public static int eventCount(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM event", Integer.class);
    }

    public static int reminderCount(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM event_reminder", Integer.class);
    }

    public static int notificationCount(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notification", Integer.class);
    }
}
