package com.project.lovesecret.support;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.project.lovesecret.support.TestAccounts.Browser;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** The Secret API (SPEC 5.6) as one browser calls it, plus direct inserts and reads of {@code secret}. */
public final class TestSecrets {

    public static final String SECRET = "SECRET";

    private TestSecrets() {}

    /** {@code POST /api/secrets}; {@code title} {@code null} leaves it out. */
    public static ResultActions write(MockMvc mvc, Browser browser, String title, String content) throws Exception {
        String body = title == null ? json("content", content) : json("title", title, "content", content);
        return writeRaw(mvc, browser, body);
    }

    public static ResultActions writeRaw(MockMvc mvc, Browser browser, String body) throws Exception {
        return send(mvc, browser, post("/api/secrets"), body);
    }

    /** Writes a Secret and returns its id; fails the test if writing fails. */
    public static long writeId(MockMvc mvc, Browser browser, String title, String content) throws Exception {
        return idOf(write(mvc, browser, title, content).andReturn(), 201, "write");
    }

    /** Writes a Secret and seals it at {@code price}; returns its id. */
    public static long sealedId(MockMvc mvc, Browser browser, String title, String content, int price)
            throws Exception {
        long id = writeId(mvc, browser, title, content);
        idOf(setPrice(mvc, browser, id, price).andReturn(), 200, "seal");
        return id;
    }

    /** {@code GET /api/secrets?author=…}; {@code author} {@code null} leaves the parameter out. */
    public static ResultActions list(MockMvc mvc, Browser browser, String author, String cursor) throws Exception {
        MockHttpServletRequestBuilder request = browser.apply(MockMvcRequestBuilders.get("/api/secrets"));
        if (author != null) {
            request.param("author", author);
        }
        if (cursor != null) {
            request.param("cursor", cursor);
        }
        return mvc.perform(request);
    }

    public static ResultActions list(MockMvc mvc, Browser browser, String author) throws Exception {
        return list(mvc, browser, author, null);
    }

    public static ResultActions get(MockMvc mvc, Browser browser, long id) throws Exception {
        return mvc.perform(browser.apply(MockMvcRequestBuilders.get("/api/secrets/" + id)));
    }

    /** {@code PATCH /api/secrets/{id}} with any JSON body. */
    public static ResultActions edit(MockMvc mvc, Browser browser, long id, String body) throws Exception {
        return send(mvc, browser, patch("/api/secrets/" + id), body);
    }

    public static ResultActions setPrice(MockMvc mvc, Browser browser, long id, int price) throws Exception {
        return setPriceRaw(mvc, browser, id, json("price", price));
    }

    public static ResultActions setPriceRaw(MockMvc mvc, Browser browser, long id, String body) throws Exception {
        return send(mvc, browser, put("/api/secrets/" + id + "/price"), body);
    }

    public static ResultActions withdraw(MockMvc mvc, Browser browser, long id) throws Exception {
        return mvc.perform(browser.apply(MockMvcRequestBuilders.delete("/api/secrets/" + id + "/price"))
                .with(csrf()));
    }

    public static ResultActions open(MockMvc mvc, Browser browser, long id, int seenPrice) throws Exception {
        return openRaw(mvc, browser, id, json("price", seenPrice));
    }

    public static ResultActions openRaw(MockMvc mvc, Browser browser, long id, String body) throws Exception {
        return send(mvc, browser, post("/api/secrets/" + id + "/open"), body);
    }

    public static ResultActions delete(MockMvc mvc, Browser browser, long id) throws Exception {
        return mvc.perform(browser.apply(MockMvcRequestBuilders.delete("/api/secrets/" + id))
                .with(csrf()));
    }

    /** {@code POST /api/saved-items} for a Secret. */
    public static ResultActions save(MockMvc mvc, Browser browser, long id) throws Exception {
        return TestSaved.save(mvc, browser, SECRET, id);
    }

    /** A Secret inserted directly (no API, no couple check); returns its id. */
    public static long insert(
            JdbcTemplate jdbc,
            long coupleId,
            long authorId,
            String title,
            String content,
            String status,
            Integer price,
            Instant at) {
        jdbc.update(
                "INSERT INTO secret (couple_id, author_id, title, content, status, price, created_at, updated_at,"
                        + " sealed_at, opened_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                coupleId,
                authorId,
                title,
                content,
                status,
                price,
                TestPairing.utc(at),
                TestPairing.utc(at),
                "PRIVATE".equals(status) ? null : TestPairing.utc(at),
                "OPENED".equals(status) ? TestPairing.utc(at) : null);
        return jdbc.queryForObject("SELECT MAX(id) FROM secret", Long.class);
    }

    /** The row as stored: status, price, title, content, sealed_at, opened_at; {@code null} once deleted. */
    public static Map<String, Object> row(JdbcTemplate jdbc, long id) {
        return jdbc
                .queryForList("SELECT status, price, title, content, sealed_at, opened_at FROM secret WHERE id = ?", id)
                .stream()
                .findFirst()
                .orElse(null);
    }

    public static String statusOf(JdbcTemplate jdbc, long id) {
        return jdbc.queryForObject("SELECT status FROM secret WHERE id = ?", String.class, id);
    }

    public static int count(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM secret", Integer.class);
    }

    /** Puts {@code balance} stars in a wallet directly (total received the same), creating it if needed. */
    public static void fillWallet(JdbcTemplate jdbc, long coupleId, long userId, int balance) {
        jdbc.update(
                "INSERT INTO star_wallet (couple_id, user_id, balance, total_received) VALUES (?, ?, ?, ?) AS new"
                        + " ON DUPLICATE KEY UPDATE balance = new.balance, total_received = new.total_received",
                coupleId,
                userId,
                balance,
                balance);
    }

    private static ResultActions send(MockMvc mvc, Browser browser, MockHttpServletRequestBuilder request, String body)
            throws Exception {
        return mvc.perform(browser.apply(request)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static long idOf(MvcResult result, int expectedStatus, String what) throws Exception {
        if (result.getResponse().getStatus() != expectedStatus) {
            throw new IllegalStateException(
                    what + " failed: " + result.getResponse().getContentAsString());
        }
        return TestPairing.id(result);
    }
}
