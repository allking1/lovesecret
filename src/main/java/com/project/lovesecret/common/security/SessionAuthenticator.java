package com.project.lovesecret.common.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

/**
 * Starts the session after the login / registration API has checked the credentials.
 *
 * <p>Logging in from our own JSON controller (instead of Spring's form login filter) means Spring does
 * not do three things for us, so this class does them:
 * <ol>
 *   <li>a new session id, so an id planted in the browser before login is worthless (session
 *       fixation);
 *   <li>a new CSRF token, so a token seen before login cannot be reused after it;
 *   <li>saving the security context in the session, so the next request is still logged in.
 * </ol>
 */
@Component
public class SessionAuthenticator {

    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();
    private final SessionAuthenticationStrategy sessionStrategy;

    public SessionAuthenticator(CsrfTokenRepository csrfTokenRepository) {
        this.sessionStrategy = new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(csrfTokenRepository)));
    }

    /** Signs {@code user} in for this browser. Also used to refresh the principal after a password change. */
    public void signIn(AuthenticatedUser user, HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());
        request.getSession(true); // so the id-change strategy has a session to rotate
        sessionStrategy.onAuthentication(authentication, request, response);
        writeNewCsrfToken(request);
        SecurityContext context = contextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        contextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
    }

    /**
     * The CSRF strategy clears the old token, but the new one is created lazily, on first use. Using it
     * now writes the new cookie into this response, so the page's next write request already carries
     * a valid token instead of failing once with 403 and retrying.
     */
    private static void writeNewCsrfToken(HttpServletRequest request) {
        if (request.getAttribute(CsrfToken.class.getName()) instanceof CsrfToken token) {
            token.getToken();
        }
    }
}
