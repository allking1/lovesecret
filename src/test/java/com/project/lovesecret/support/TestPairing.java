package com.project.lovesecret.support;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import com.project.lovesecret.support.TestAccounts.Browser;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Pairing through the real API (pair codes, requests, couples), plus direct inserts for setups that
 * the API cannot build quickly (many senders, old requests). Later slices use {@link #pair} to start
 * from a couple.
 */
public final class TestPairing {

    /** Codes that are valid in format but belong to nobody unless a test says so. */
    private static final String UNUSED_CODE_PREFIX = "ZZZZ";

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private TestPairing() {}

    /** Two signed-in users who are a couple. */
    public record Pair(Browser a, Browser b, long coupleId) {}

    public static Browser register(MockMvc mvc, String email, String displayName) throws Exception {
        return TestAccounts.register(mvc, email, TestAccounts.PASSWORD, displayName, false);
    }

    public static String pairCode(MockMvc mvc, Browser browser) throws Exception {
        MvcResult result =
                mvc.perform(browser.apply(get("/api/users/me/pair-code"))).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.pairCode");
    }

    public static ResultActions send(MockMvc mvc, Browser sender, String code) throws Exception {
        return mvc.perform(sender.apply(post("/api/pair-requests"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("pairCode", code)));
    }

    /** Sends from {@code sender} to {@code receiver}'s current code; returns the new request id. */
    public static long sendTo(MockMvc mvc, Browser sender, Browser receiver) throws Exception {
        MvcResult result = send(mvc, sender, pairCode(mvc, receiver)).andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException(
                    "send failed: " + result.getResponse().getContentAsString());
        }
        return id(result);
    }

    /** {@code POST /api/pair-requests/{id}/{action}} as {@code browser}. */
    public static ResultActions act(MockMvc mvc, Browser browser, long requestId, String action) throws Exception {
        return mvc.perform(browser.apply(post("/api/pair-requests/" + requestId + "/" + action))
                .with(csrf()));
    }

    /** Registers two people and pairs them through the API. */
    public static Pair pair(MockMvc mvc, String emailA, String emailB) throws Exception {
        Browser a = register(mvc, emailA, "An");
        Browser b = register(mvc, emailB, "Bình");
        long requestId = sendTo(mvc, a, b);
        MvcResult accepted = act(mvc, b, requestId, "accept").andReturn();
        if (accepted.getResponse().getStatus() != 200) {
            throw new IllegalStateException(
                    "accept failed: " + accepted.getResponse().getContentAsString());
        }
        return new Pair(a, b, id(accepted));
    }

    public static long id(MvcResult result) throws Exception {
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    /** A valid code nobody owns ({@code ZZZZ} + 4 symbols); distinct per call. */
    public static String unusedCode() {
        String alphabet = "23456789ABCDEFGHJKMNPQRSTUVWXY"; // without Z, so it never repeats the prefix
        int n = SEQUENCE.incrementAndGet();
        StringBuilder suffix = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            suffix.append(alphabet.charAt(n % alphabet.length()));
            n /= alphabet.length();
        }
        return UNUSED_CODE_PREFIX + suffix;
    }

    /** A user inserted directly (no session, no BCrypt): for concurrency tests that call services. */
    public static long insertUser(JdbcTemplate jdbc, String displayName, Instant now) {
        int n = SEQUENCE.incrementAndGet();
        String code = "Y" + unusedCode().substring(1);
        jdbc.update(
                "INSERT INTO users (email, password_hash, display_name, pair_code, created_at) VALUES (?, ?, ?, ?, ?)",
                "user" + n + "@mail.com",
                "{noop}unused",
                displayName,
                code,
                utc(now));
        return jdbc.queryForObject("SELECT id FROM users WHERE pair_code = ?", Long.class, code);
    }

    /** An ACTIVE couple inserted directly (no API), with both users pointing at it; returns its id. */
    public static long insertCouple(JdbcTemplate jdbc, long userA, long userB, Instant now) {
        jdbc.update(
                "INSERT INTO couple (user1_id, user2_id, status, created_at) VALUES (?, ?, 'ACTIVE', ?)",
                Math.min(userA, userB),
                Math.max(userA, userB),
                utc(now));
        long coupleId = jdbc.queryForObject("SELECT MAX(id) FROM couple", Long.class);
        jdbc.update("UPDATE users SET current_couple_id = ? WHERE id IN (?, ?)", coupleId, userA, userB);
        return coupleId;
    }

    /** Puts a couple into PAUSED directly, as the breakup does (SPEC 4.2), for tests that need no API. */
    public static void pause(JdbcTemplate jdbc, long coupleId, long pausedBy, Instant now) {
        jdbc.update(
                "UPDATE couple SET status = 'PAUSED', paused_at = ?, paused_by_id = ? WHERE id = ?",
                utc(now),
                pausedBy,
                coupleId);
    }

    public static String pairCodeOf(JdbcTemplate jdbc, long userId) {
        return jdbc.queryForObject("SELECT pair_code FROM users WHERE id = ?", String.class, userId);
    }

    /** A PENDING request inserted directly, e.g. created long ago or from many senders at once. */
    public static long insertPendingRequest(JdbcTemplate jdbc, long senderId, long receiverId, Instant createdAt) {
        jdbc.update(
                "INSERT INTO pair_request (sender_id, receiver_id, status, created_at) VALUES (?, ?, 'PENDING', ?)",
                senderId,
                receiverId,
                utc(createdAt));
        return jdbc.queryForObject("SELECT MAX(id) FROM pair_request", Long.class);
    }

    /**
     * An instant as the UTC wall-clock value Hibernate writes ({@code hibernate.jdbc.time_zone: UTC}).
     * A {@code java.sql.Timestamp} would be converted with the JVM's zone and land 7 hours off.
     */
    public static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    public static long userId(JdbcTemplate jdbc, String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    public static String statusOf(JdbcTemplate jdbc, long requestId) {
        return jdbc.queryForObject("SELECT status FROM pair_request WHERE id = ?", String.class, requestId);
    }
}
