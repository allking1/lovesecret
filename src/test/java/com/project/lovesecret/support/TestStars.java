package com.project.lovesecret.support;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.project.lovesecret.support.TestAccounts.Browser;
import java.time.Instant;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** The star API (SPEC 5.5) as one browser calls it, plus direct inserts and reads of the star tables. */
public final class TestStars {

    private TestStars() {}

    public static ResultActions give(MockMvc mvc, Browser browser, int amount, String message) throws Exception {
        return giveRaw(mvc, browser, json("amount", amount, "message", message));
    }

    /** {@code POST /api/star-gifts} with any JSON body, e.g. a field left out. */
    public static ResultActions giveRaw(MockMvc mvc, Browser browser, String body) throws Exception {
        return mvc.perform(browser.apply(post("/api/star-gifts"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    /** Gives stars and returns the gift's id; fails the test if giving fails. */
    public static long giveId(MockMvc mvc, Browser browser, int amount, String message) throws Exception {
        MvcResult result = give(mvc, browser, amount, message).andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException(
                    "give failed: " + result.getResponse().getContentAsString());
        }
        return TestPairing.id(result);
    }

    public static ResultActions wallet(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(MockMvcRequestBuilders.get("/api/star-wallets/me")));
    }

    /** {@code GET /api/star-gifts?direction=…}; {@code direction} {@code null} leaves the parameter out. */
    public static ResultActions list(MockMvc mvc, Browser browser, String direction) throws Exception {
        return list(mvc, browser, direction, null);
    }

    public static ResultActions list(MockMvc mvc, Browser browser, String direction, String cursor) throws Exception {
        var request = browser.apply(MockMvcRequestBuilders.get("/api/star-gifts"));
        if (direction != null) {
            request.param("direction", direction);
        }
        if (cursor != null) {
            request.param("cursor", cursor);
        }
        return mvc.perform(request);
    }

    public static ResultActions get(MockMvc mvc, Browser browser, long giftId) throws Exception {
        return mvc.perform(browser.apply(MockMvcRequestBuilders.get("/api/star-gifts/" + giftId)));
    }

    /** A gift inserted directly (no API, no quota, no wallet); returns its id. */
    public static long insertGift(
            JdbcTemplate jdbc, long coupleId, long giverId, long receiverId, int amount, String message, Instant at) {
        jdbc.update(
                "INSERT INTO star_gift (couple_id, giver_id, receiver_id, amount, message, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?)",
                coupleId,
                giverId,
                receiverId,
                amount,
                message,
                TestPairing.utc(at));
        return jdbc.queryForObject("SELECT MAX(id) FROM star_gift", Long.class);
    }

    public static int giftCount(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM star_gift", Integer.class);
    }

    public static int walletCount(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM star_wallet", Integer.class);
    }

    /** {@code [balance, total_received]} of a wallet; {@code null} when it has no row yet. */
    public static int[] walletOf(JdbcTemplate jdbc, long coupleId, long userId) {
        return jdbc
                .query(
                        "SELECT balance, total_received FROM star_wallet WHERE couple_id = ? AND user_id = ?",
                        (rs, n) -> new int[] {rs.getInt(1), rs.getInt(2)},
                        coupleId,
                        userId)
                .stream()
                .findFirst()
                .orElse(null);
    }

    /** Stars counted against the daily limit, over every day. */
    public static int starsCounted(JdbcTemplate jdbc, long userId) {
        Integer used = jdbc.queryForObject(
                "SELECT COALESCE(SUM(used), 0) FROM daily_quota WHERE user_id = ? AND quota_type = 'STAR_GIFT'",
                Integer.class,
                userId);
        return used == null ? 0 : used;
    }
}
