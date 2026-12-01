package com.project.lovesecret.support;

import static com.project.lovesecret.support.RealCsrf.csrf;
import static com.project.lovesecret.support.TestAccounts.json;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.project.lovesecret.support.TestAccounts.Browser;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** The Status API (SPEC 5.4) as one browser calls it. */
public final class TestStatus {

    private TestStatus() {}

    public static ResultActions board(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(get("/api/statuses")));
    }

    public static ResultActions set(MockMvc mvc, Browser browser, String content) throws Exception {
        return mvc.perform(browser.apply(put("/api/statuses/me"))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("content", content)));
    }

    public static ResultActions clear(MockMvc mvc, Browser browser) throws Exception {
        return mvc.perform(browser.apply(delete("/api/statuses/me")).with(csrf()));
    }
}
