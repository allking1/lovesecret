package com.project.lovesecret.common.security;

import org.springframework.security.web.authentication.RememberMeServices;
import org.springframework.security.web.authentication.logout.LogoutHandler;

/**
 * "Remember me" (SPEC BR-AC-6) as Spring Security sees it: signs a browser in again from its
 * long-lived cookie when the session is gone, and forgets the browser on logout. Implemented by the
 * {@code auth} module, which owns the token table.
 */
public interface PersistentLoginServices extends RememberMeServices, LogoutHandler {

    /**
     * Shared secret between the authentication this service creates and Spring's
     * {@code RememberMeAuthenticationProvider}, which only accepts tokens made with the same key.
     */
    String authenticationKey();
}
