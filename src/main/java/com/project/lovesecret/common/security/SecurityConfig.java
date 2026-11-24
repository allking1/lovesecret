package com.project.lovesecret.common.security;

import com.project.lovesecret.common.error.ErrorCode;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.security.web.authentication.rememberme.RememberMeAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Session-cookie authentication with CSRF protection (SPEC §2).
 *
 * <ul>
 *   <li><b>Deny by default.</b> Static frontend files are public, every {@code /api/**} call needs
 *       login, and anything else is refused. Public endpoints (register, login) are listed one by
 *       one, never with a wildcard, so a new endpoint is protected unless someone opens it on purpose.
 *   <li><b>Sessions:</b> login is a JSON API ({@code POST /api/sessions}, see
 *       {@link SessionAuthenticator}); logout is Spring's own logout filter on
 *       {@code DELETE /api/sessions/current}. A session whose password changed meanwhile is dropped
 *       by {@link SessionValidationFilter}; "remember me" ({@link PersistentLoginServices}) signs the
 *       browser in again when the session expired (SPEC BR-AC-6).
 *   <li><b>CSRF</b> is Spring Security's own token check, in SPA mode because the pages are static
 *       files (there is no server-rendered form to put a hidden {@code _csrf} field in). Spring
 *       sends the token with every response in the {@value #CSRF_COOKIE} cookie (readable by JS);
 *       {@code js/api.js} sends it back in the {@value #CSRF_HEADER} header on every
 *       POST/PUT/PATCH/DELETE. Another site cannot read our cookie, so it cannot forge the header.
 *   <li>No form login, HTTP Basic or redirects: the API answers 401/403 with the SPEC §2 JSON body.
 *   <li><b>Content-Security-Policy</b> ({@value #CONTENT_SECURITY_POLICY}): only scripts served by
 *       this app run, so even if some user text slipped into the page as HTML it could not execute.
 *       Inline style <i>attributes</i> stay allowed because the design system tunes component
 *       variables with {@code style="--cluster-gap: …"}; user data never goes into {@code style}.
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    /** Named after the app so other apps on another localhost port do not overwrite it. */
    public static final String CSRF_COOKIE = "LOVESECRET_XSRF";

    public static final String CSRF_HEADER = "X-XSRF-TOKEN";

    /** Must match {@code server.servlet.session.cookie.name}; deleted on logout. */
    public static final String SESSION_COOKIE = "LOVESECRET_SESSION";

    public static final String LOGOUT_PATH = "/api/sessions/current";

    /** The REST API; the session check and "remember me" only run for these requests. */
    public static final RequestMatcher API_REQUESTS = PathPatternRequestMatcher.pathPattern("/api/**");

    public static final String CONTENT_SECURITY_POLICY = "default-src 'self'; script-src 'self'; style-src 'self'; "
            + "style-src-attr 'unsafe-inline'; img-src 'self' data:; object-src 'none'; base-uri 'self'; "
            + "form-action 'self'; frame-ancestors 'none'";

    /**
     * Static files of the frontend (see src/main/resources/static). Pages live at the root or one
     * folder per module ({@code /auth/login.html} with its {@code /auth/login.js}); deeper paths stay
     * denied.
     */
    private static final String[] STATIC_RESOURCES = {
        "/", "/*.html", "/*/*.html", "/*/*.js", "/css/**", "/js/**", "/fonts/**", "/img/**", "/favicon.ico", "/error"
    };

    /** Endpoints callable without a session: register and login (SPEC 5.1). */
    private static final String[] PUBLIC_POST_ENDPOINTS = {"/api/users", "/api/sessions"};

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            ApiErrorWriter errorWriter,
            CsrfTokenRepository csrfTokenRepository,
            SessionValidator sessionValidator,
            PersistentLoginServices persistentLogins)
            throws Exception {
        // The container's /error dispatch (an exception escaped a filter) must reach ApiErrorController
        // whatever the original method was; otherwise a 500 would turn into 401/403.
        http.authorizeHttpRequests(auth -> auth.dispatcherTypeMatchers(DispatcherType.ERROR)
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, PUBLIC_POST_ENDPOINTS)
                        .permitAll()
                        // Before the static patterns, so "/*/*.js" can never open an /api path.
                        .requestMatchers("/api/**")
                        .authenticated()
                        .requestMatchers(HttpMethod.GET, STATIC_RESOURCES)
                        .permitAll()
                        .anyRequest()
                        .denyAll())
                .csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokenRepository))
                // The app never redirects after login, so remembering the request that hit 401
                // is useless; disabling it also stops anonymous requests from creating sessions.
                .requestCache(cache -> cache.disable())
                .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.SAME_ORIGIN)))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                // Logout still needs the CSRF header: the logout filter runs after the CSRF filter.
                .logout(logout -> logout.logoutRequestMatcher(
                                PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.DELETE, LOGOUT_PATH))
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT))
                        .deleteCookies(SESSION_COOKIE))
                // Also registers persistentLogins as a logout handler, which forgets the browser.
                .rememberMe(remember ->
                        remember.rememberMeServices(persistentLogins).key(persistentLogins.authenticationKey()))
                .addFilterBefore(new SessionValidationFilter(sessionValidator), RememberMeAuthenticationFilter.class)
                .exceptionHandling(ex -> ex.authenticationEntryPoint(
                                (request, response, e) -> errorWriter.write(response, ErrorCode.UNAUTHENTICATED))
                        .accessDeniedHandler((request, response, e) -> errorWriter.write(
                                response, e instanceof CsrfException ? ErrorCode.CSRF_INVALID : ErrorCode.FORBIDDEN)));
        return http.build();
    }

    /** {@code {bcrypt}…} hashes; the prefix lets a future algorithm coexist without a migration. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /** One instance shared by the CSRF filter and {@link SessionAuthenticator} (token rotation on login). */
    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieName(CSRF_COOKIE);
        repository.setHeaderName(CSRF_HEADER);
        return repository;
    }
}
