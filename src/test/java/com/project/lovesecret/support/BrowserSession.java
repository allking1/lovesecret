package com.project.lovesecret.support;

import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Sends a session the way a browser does: through its session cookie. MockMvc's {@code .session(…)}
 * alone attaches the session without a "requested session id", and Spring 7's mock request then
 * reports no valid requested session, so session-fixation protection (rightly) has nothing to rotate.
 */
public final class BrowserSession {

    private BrowserSession() {}

    public static RequestPostProcessor of(MockHttpSession session) {
        return request -> {
            request.setSession(session);
            request.setRequestedSessionId(session.getId());
            request.setRequestedSessionIdFromCookie(true);
            return request;
        };
    }
}
