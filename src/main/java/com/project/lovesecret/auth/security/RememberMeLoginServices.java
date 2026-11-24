package com.project.lovesecret.auth.security;

import com.project.lovesecret.auth.AuthProperties;
import com.project.lovesecret.auth.service.AutoLoginOutcome;
import com.project.lovesecret.auth.service.RememberMeService;
import com.project.lovesecret.common.security.AuthenticatedUser;
import com.project.lovesecret.common.security.PersistentLoginServices;
import com.project.lovesecret.common.security.SecurityConfig;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.RememberMeAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;

/**
 * Plugs {@link RememberMeService} into Spring Security (SPEC BR-AC-6) and owns the
 * {@value #COOKIE} cookie: HttpOnly (JavaScript, hence an XSS bug, cannot read it), SameSite=Lax,
 * Secure whenever the request came over HTTPS.
 */
@Component
public class RememberMeLoginServices implements PersistentLoginServices {

    public static final String COOKIE = "LOVESECRET_REMEMBER";

    /**
     * Explicit sign-in requests never restore a login from the cookie: the user is replacing it, and
     * restoring first would rotate a token that is about to be forgotten.
     */
    private static final RequestMatcher SIGN_IN_REQUESTS = new OrRequestMatcher(
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/sessions"),
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/users"));

    /** Per start-up: the tokens it signs only live inside this process (in sessions). */
    private final String key = UUID.randomUUID().toString();

    private final RememberMeService rememberMe;
    private final Duration lifetime;

    public RememberMeLoginServices(RememberMeService rememberMe, AuthProperties properties) {
        this.rememberMe = rememberMe;
        this.lifetime = properties.rememberMe().duration();
    }

    @Override
    public String authenticationKey() {
        return key;
    }

    /** Called by Spring's remember-me filter when the request carries no logged-in session. */
    @Override
    public Authentication autoLogin(HttpServletRequest request, HttpServletResponse response) {
        String cookie = cookieValue(request).orElse(null);
        // Only API calls restore a login: a page load fetches /api/users/me anyway, and restoring on every
        // static file would rotate the token (and start sessions) for each image and stylesheet.
        if (cookie == null || !SecurityConfig.API_REQUESTS.matches(request) || SIGN_IN_REQUESTS.matches(request)) {
            return null;
        }
        AutoLoginOutcome outcome = rememberMe.autoLogin(cookie);
        return switch (outcome) {
            case AutoLoginOutcome.SignedIn signedIn -> {
                if (signedIn.newCookieValue() != null) {
                    writeCookie(request, response, signedIn.newCookieValue(), lifetime);
                }
                AuthenticatedUser user = new AuthenticatedUser(signedIn.userId(), signedIn.credentialsVersion());
                yield new RememberMeAuthenticationToken(key, user, List.of());
            }
            case AutoLoginOutcome.Rejected rejected -> {
                clearCookie(request, response);
                yield null;
            }
            case AutoLoginOutcome.TheftDetected theft -> {
                clearCookie(request, response);
                yield null;
            }
        };
    }

    @Override
    public void loginFail(HttpServletRequest request, HttpServletResponse response) {
        clearCookie(request, response);
    }

    /** Not used: our login API issues the cookie itself, see {@link #remember}. */
    @Override
    public void loginSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {}

    /** Logout handler: forget this browser. */
    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        forgetThisBrowser(request, response);
    }

    /**
     * Starts a remember-me login on this browser. Nothing is issued if the password changed after the
     * login checked it; the session then also ends on its next request.
     */
    public void remember(
            long userId, int credentialsVersion, HttpServletRequest request, HttpServletResponse response) {
        rememberMe
                .issue(userId, credentialsVersion)
                .ifPresent(value -> writeCookie(request, response, value, lifetime));
    }

    /** Deletes this browser's token (if any) and clears the cookie. */
    public void forgetThisBrowser(HttpServletRequest request, HttpServletResponse response) {
        cookieValue(request).ifPresent(cookie -> {
            rememberMe.forget(cookie);
            clearCookie(request, response);
        });
    }

    /** Series of the remember-me login this request carries, to keep it on a password change. */
    public Optional<String> currentSeries(HttpServletRequest request) {
        return cookieValue(request).flatMap(RememberMeService::seriesOf);
    }

    private static Optional<String> cookieValue(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        return Arrays.stream(cookies)
                .filter(c -> COOKIE.equals(c.getName()))
                .map(Cookie::getValue)
                .findFirst();
    }

    private static void writeCookie(
            HttpServletRequest request, HttpServletResponse response, String value, Duration maxAge) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE, value)
                .httpOnly(true)
                .secure(request.isSecure())
                .sameSite("Lax")
                .path("/")
                .maxAge(maxAge)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private static void clearCookie(HttpServletRequest request, HttpServletResponse response) {
        writeCookie(request, response, "", Duration.ZERO);
    }
}
