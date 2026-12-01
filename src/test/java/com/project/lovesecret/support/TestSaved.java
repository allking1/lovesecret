package com.project.lovesecret.support;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.project.lovesecret.support.TestAccounts.Browser;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** The saved-items API (SPEC 5.9) as one browser calls it. */
public final class TestSaved {

    public static final String DIARY_ENTRY = "DIARY_ENTRY";

    private TestSaved() {}

    public static ResultActions save(MockMvc mvc, Browser browser, String sourceType, long sourceId) throws Exception {
        return mvc.perform(browser.apply(post("/api/saved-items"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("sourceType", sourceType, "sourceId", sourceId)));
    }

    /** Saves a diary entry and returns the saved item id; fails the test if saving fails. */
    public static long saveEntry(MockMvc mvc, Browser browser, long entryId) throws Exception {
        MvcResult result = save(mvc, browser, DIARY_ENTRY, entryId).andReturn();
        if (result.getResponse().getStatus() != 201) {
            throw new IllegalStateException(
                    "save failed: " + result.getResponse().getContentAsString());
        }
        return TestPairing.id(result);
    }

    public static ResultActions list(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(get("/api/saved-items")));
    }

    public static ResultActions list(MockMvc mvc, Browser browser, String cursor) throws Exception {
        return mvc.perform(browser.apply(get("/api/saved-items").param("cursor", cursor)));
    }

    public static ResultActions item(MockMvc mvc, Browser browser, long savedItemId) throws Exception {
        return mvc.perform(browser.apply(get("/api/saved-items/" + savedItemId)));
    }

    public static ResultActions unsave(MockMvc mvc, Browser browser, long savedItemId) throws Exception {
        return mvc.perform(
                browser.apply(delete("/api/saved-items/" + savedItemId)).with(csrf()));
    }

    public static int savedCount(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM saved_item", Integer.class);
    }
}
