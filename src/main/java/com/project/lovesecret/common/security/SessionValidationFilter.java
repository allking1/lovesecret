package com.project.lovesecret.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Drops a session whose principal is no longer valid (password changed elsewhere, SPEC BR-AC-4),
 * before the request goes on. Placed before the remember-me filter: a browser that still holds a
 * valid remember-me token is signed in again in the same request; any other gets 401.
 *
 * <p>Why a check on every request instead of a list of sessions to kill: a login that commits just
 * before a password change could register its session after the list was cleared and survive with
 * the old password. Comparing a version read under the row lock has no such gap (DATA-MODEL §3.16).
 *
 * <p>Created in {@code SecurityConfig}, not a {@code @Component}: as a bean Spring Boot would also
 * register it as a plain servlet filter outside the security chain.
 */
public class SessionValidationFilter extends OncePerRequestFilter {

    private final SessionValidator validator;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    public SessionValidationFilter(SessionValidator validator) {
        this.validator = validator;
    }

    /** Static files need no check: it would cost a database read for every image and stylesheet. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !SecurityConfig.API_REQUESTS.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = contextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.getPrincipal() instanceof AuthenticatedUser user
                && !validator.isStillValid(user)) {
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.invalidate();
            }
            contextHolder.clearContext();
        }
        chain.doFilter(request, response);
    }
}
